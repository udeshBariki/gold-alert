package com.goldalert.app

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.WebSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Foreground service (type dataSync) that maintains the live Delta Exchange India WebSocket feed,
 * holds a partial wake lock, runs the 30s/60s feed watchdog, handles network switches, triggers
 * looping alarms + optional Telegram alerts, and automatically shuts down after 5.5 hours.
 */
class AlertService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var deltaClient: DeltaClient
    private lateinit var alarmController: AlarmController
    private lateinit var telegramNotifier: TelegramNotifier
    private lateinit var notificationManager: NotificationManager

    private var wakeLock: PowerManager.WakeLock? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var activeSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var restFallbackJob: Job? = null
    private var watchdogJob: Job? = null
    private var sessionTimerJob: Job? = null

    private val isRunning = AtomicBoolean(false)
    private val isWsConnected = AtomicBoolean(false)
    private val reconnectAttempt = AtomicInteger(0)
    private val lastTickElapsedMs = AtomicLong(0L)
    private val feedLostWarningPosted = AtomicBoolean(false)
    private val lastNotificationUpdateMs = AtomicLong(0L)

    override fun onCreate() {
        super.onCreate()
        AppState.init(this)
        deltaClient = DeltaClient()
        alarmController = AlarmController(this)
        telegramNotifier = TelegramNotifier()
        notificationManager = getSystemService(NotificationManager::class.java)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitoringAndSelf(autoStopped = false)
                return START_NOT_STICKY
            }
            ACTION_DISMISS_ALARM -> {
                dismissActiveAlarm()
                return if (isRunning.get()) START_STICKY else START_NOT_STICKY
            }
            ACTION_TEST_ALARM -> {
                alarmController.startAlarm(durationMs = 5_000L)
                return if (isRunning.get()) START_STICKY else START_NOT_STICKY
            }
            else -> {
                startMonitoring()
                return START_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startMonitoring() {
        if (!isRunning.compareAndSet(false, true)) {
            updateForegroundNotification(force = true)
            return
        }

        val nowWall = System.currentTimeMillis()
        val endsAt = nowWall + SESSION_TIMEOUT_MS
        AppState.setMonitoringStarted(nowWall, endsAt)
        lastTickElapsedMs.set(SystemClock.elapsedRealtime())
        feedLostWarningPosted.set(false)

        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID_FOREGROUND,
            buildMonitoringNotification(),
            foregroundType
        )

        acquireWakeLock()
        registerNetworkMonitor()

        // Immediately load initial price over REST so the UI shows XAUTUSD without waiting for WS.
        serviceScope.launch { fetchRestOnce() }
        connectWebSocketNow()
        startWatchdogLoop()
        startSessionAutoStopTimer()
    }

    private fun acquireWakeLock() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "GoldAlert::MonitoringWakeLock"
        ).apply {
            setReferenceCounted(false)
            // 5 minutes buffer beyond the 5.5h auto-stop timer.
            acquire(SESSION_TIMEOUT_MS + 300_000L)
        }
    }

    private fun registerNetworkMonitor() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        connectivityManager = cm

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (!isRunning.get()) return
                // Network restored or switched (e.g. Wi-Fi <-> Mobile): reconnect immediately.
                reconnectAttempt.set(0)
                if (!isWsConnected.get()) {
                    AppState.setConnectionStatus(ConnectionStatus.RECONNECTING)
                    updateForegroundNotification(force = true)
                    connectWebSocketNow()
                    serviceScope.launch { fetchRestOnce() }
                }
            }

            override fun onLost(network: Network) {
                if (!isRunning.get()) return
                val activeCaps = cm.getNetworkCapabilities(cm.activeNetwork)
                val hasInternet = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                if (!hasInternet) {
                    isWsConnected.set(false)
                    closeActiveSocketQuietly()
                    AppState.setConnectionStatus(ConnectionStatus.RECONNECTING, "Network unavailable")
                    updateForegroundNotification(force = true)
                    startRestFallbackLoop()
                }
            }
        }
        networkCallback = callback
        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            // Watchdog and backoff reconnect still cover network changes if callback registration fails.
        }
    }

    private fun connectWebSocketNow() {
        if (!isRunning.get()) return
        reconnectJob?.cancel()
        closeActiveSocketQuietly()

        val ws = deltaClient.connectWebSocket { event ->
            if (!isRunning.get()) return@connectWebSocket
            when (event) {
                is DeltaClient.WsEvent.Connected -> {
                    isWsConnected.set(true)
                    reconnectAttempt.set(0)
                    stopRestFallbackLoop()
                    AppState.setConnectionStatus(ConnectionStatus.LIVE)
                    updateForegroundNotification(force = true)
                }
                is DeltaClient.WsEvent.Ticker -> {
                    handleIncomingTick(event.snapshot)
                }
                is DeltaClient.WsEvent.Heartbeat -> {
                    // Heartbeats confirm socket liveness, while watchdog tracks actual price ticks.
                }
                is DeltaClient.WsEvent.Disconnected -> {
                    isWsConnected.set(false)
                    if (isRunning.get()) {
                        AppState.setConnectionStatus(ConnectionStatus.RECONNECTING, event.reason)
                        updateForegroundNotification(force = true)
                        scheduleReconnect()
                        startRestFallbackLoop()
                    }
                }
            }
        }
        activeSocket = ws
    }

    private fun scheduleReconnect() {
        if (!isRunning.get()) return
        reconnectJob?.cancel()
        val attempt = reconnectAttempt.incrementAndGet()
        val backoffMs = (1_000L shl (attempt - 1).coerceAtMost(3)).coerceAtMost(10_000L)
        reconnectJob = serviceScope.launch {
            delay(backoffMs)
            if (isRunning.get() && !isWsConnected.get()) {
                connectWebSocketNow()
            }
        }
    }

    private fun startRestFallbackLoop() {
        if (restFallbackJob?.isActive == true) return
        restFallbackJob = serviceScope.launch {
            while (isActive && isRunning.get() && !isWsConnected.get()) {
                fetchRestOnce()
                delay(REST_FALLBACK_INTERVAL_MS)
            }
        }
    }

    private fun stopRestFallbackLoop() {
        restFallbackJob?.cancel()
        restFallbackJob = null
    }

    private fun fetchRestOnce() {
        deltaClient.fetchTickerRest().onSuccess { snapshot ->
            if (isRunning.get()) {
                handleIncomingTick(snapshot)
            }
        }
    }

    private fun handleIncomingTick(snapshot: TickerSnapshot) {
        lastTickElapsedMs.set(SystemClock.elapsedRealtime())
        clearFeedLostWarningIfNeeded()

        val status = if (isWsConnected.get()) ConnectionStatus.LIVE else ConnectionStatus.RECONNECTING
        AppState.setConnectionStatus(status)

        val newlyTriggered = AppState.onPriceTick(snapshot)
        updateForegroundNotification(force = false)

        if (newlyTriggered.isNotEmpty()) {
            val state = AppState.uiState.value
            val currentPrice = snapshot.priceFor(state.priceBasis)
                ?: state.activePrice
                ?: newlyTriggered.last().triggeredPrice
                ?: newlyTriggered.last().targetPrice

            triggerAlarmForAlerts(newlyTriggered, currentPrice, state.priceBasis, state.telegramConfig)
        }
    }

    private fun triggerAlarmForAlerts(
        alerts: List<PriceAlert>,
        currentPrice: Double,
        basis: PriceBasis,
        telegramConfig: TelegramConfig
    ) {
        alarmController.startAlarm(durationMs = AlarmController.AUTO_STOP_MS) {
            AppState.clearActiveAlarm()
        }

        val primary = alerts.last()
        postAlarmNotification(primary, currentPrice, basis, alerts.size)

        if (telegramConfig.isConfigured) {
            for (alert in alerts) {
                serviceScope.launch {
                    telegramNotifier.sendAlert(telegramConfig, alert, currentPrice, basis)
                }
            }
        }
    }

    private fun dismissActiveAlarm() {
        alarmController.stopAlarm()
        AppState.clearActiveAlarm()
        notificationManager.cancel(NOTIFICATION_ID_ALARM)
    }

    private fun startWatchdogLoop() {
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            var lastForcedReconnectAt = 0L
            while (isActive && isRunning.get()) {
                delay(WATCHDOG_POLL_MS)
                val now = SystemClock.elapsedRealtime()
                val silentMs = now - lastTickElapsedMs.get()

                if (silentMs >= FEED_LOST_WARNING_MS) {
                    AppState.setConnectionStatus(ConnectionStatus.FEED_STALE, "No price tick for 60s")
                    updateForegroundNotification(force = true)
                    postFeedLostWarningIfNeeded()
                    if (now - lastForcedReconnectAt >= FEED_RECONNECT_MS) {
                        lastForcedReconnectAt = now
                        isWsConnected.set(false)
                        connectWebSocketNow()
                        fetchRestOnce()
                    }
                } else if (silentMs >= FEED_RECONNECT_MS && now - lastForcedReconnectAt >= FEED_RECONNECT_MS) {
                    lastForcedReconnectAt = now
                    isWsConnected.set(false)
                    AppState.setConnectionStatus(ConnectionStatus.RECONNECTING, "Feed quiet for 30s — reconnecting")
                    updateForegroundNotification(force = true)
                    connectWebSocketNow()
                    fetchRestOnce()
                }
            }
        }
    }

    private fun startSessionAutoStopTimer() {
        sessionTimerJob?.cancel()
        sessionTimerJob = serviceScope.launch {
            delay(SESSION_TIMEOUT_MS)
            if (isRunning.get()) {
                stopMonitoringAndSelf(autoStopped = true)
            }
        }
    }

    private fun postFeedLostWarningIfNeeded() {
        if (!feedLostWarningPosted.compareAndSet(false, true)) return
        val openAppIntent = createOpenAppPendingIntent()
        val notification = NotificationCompat.Builder(this, GoldAlertApp.CHANNEL_FEED_WARNING)
            .setSmallIcon(R.drawable.ic_stat_gold_alert)
            .setContentTitle("Price feed lost - alerts are NOT being checked")
            .setContentText("No XAUTUSD ticks received for 60s. Check network; Gold Alert keeps retrying.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "No XAUTUSD price updates from Delta Exchange India for 60 seconds. Alerts are NOT being checked until the connection recovers."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .build()
        notificationManager.notify(NOTIFICATION_ID_FEED_WARNING, notification)
    }

    private fun clearFeedLostWarningIfNeeded() {
        if (feedLostWarningPosted.compareAndSet(true, false)) {
            notificationManager.cancel(NOTIFICATION_ID_FEED_WARNING)
        }
    }

    private fun postAlarmNotification(
        alert: PriceAlert,
        currentPrice: Double,
        basis: PriceBasis,
        hitCount: Int
    ) {
        val openAppIntent = createOpenAppPendingIntent()
        val dismissIntent = PendingIntent.getBroadcast(
            this,
            REQ_DISMISS_ALARM,
            Intent(this, AlarmActionReceiver::class.java).setAction(AlarmActionReceiver.ACTION_DISMISS_ALARM),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dirLabel = if (alert.direction == AlertDirection.ABOVE) "rose to" else "dropped to"
        val title = if (hitCount > 1) {
            "XAUTUSD hit ${AlertEvaluator.formatPrice(alert.targetPrice)} (+${hitCount - 1} more)"
        } else {
            "XAUTUSD hit ${AlertEvaluator.formatPrice(alert.targetPrice)}"
        }
        val body = buildString {
            append("Price $dirLabel ${AlertEvaluator.formatPrice(currentPrice)} (${basis.label})")
            if (alert.note.isNotBlank()) {
                append("\nNote: ${alert.note}")
            }
        }

        val notification = NotificationCompat.Builder(this, GoldAlertApp.CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_gold_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(openAppIntent)
            .addAction(0, "Dismiss", dismissIntent)
            .build()

        notificationManager.notify(NOTIFICATION_ID_ALARM, notification)
    }

    private fun postSessionAutoStopNotification() {
        val notification = NotificationCompat.Builder(this, GoldAlertApp.CHANNEL_SESSION)
            .setSmallIcon(R.drawable.ic_stat_gold_alert)
            .setContentTitle("Gold Alert turned OFF automatically")
            .setContentText("Your 5.5-hour trading session timer finished. Turn it back ON for your next session.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(createOpenAppPendingIntent())
            .build()
        notificationManager.notify(NOTIFICATION_ID_SESSION_END, notification)
    }

    private fun buildMonitoringNotification(): Notification {
        val state = AppState.uiState.value
        val priceText = state.activePrice?.let { "$${AlertEvaluator.formatPrice(it)}" } ?: "Waiting for price…"
        val activeCount = state.alerts.count { !it.isTriggered }
        val subtitle = "XAUTUSD $priceText · ${state.connectionStatus.label} · $activeCount armed"

        val stopPendingIntent = PendingIntent.getBroadcast(
            this,
            REQ_STOP_SERVICE,
            Intent(this, AlarmActionReceiver::class.java).setAction(AlarmActionReceiver.ACTION_STOP_SERVICE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, GoldAlertApp.CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_stat_gold_alert)
            .setContentTitle("Gold Alert is ON")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(createOpenAppPendingIntent())
            .addAction(0, "Stop", stopPendingIntent)
            .build()
    }

    private fun updateForegroundNotification(force: Boolean) {
        if (!isRunning.get()) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastNotificationUpdateMs.get() < NOTIFICATION_THROTTLE_MS) return
        lastNotificationUpdateMs.set(now)
        notificationManager.notify(NOTIFICATION_ID_FOREGROUND, buildMonitoringNotification())
    }

    private fun createOpenAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun closeActiveSocketQuietly() {
        val ws = activeSocket
        activeSocket = null
        try {
            ws?.close(1000, "Resetting connection")
        } catch (_: Exception) {
        }
    }

    private fun stopMonitoringAndSelf(autoStopped: Boolean) {
        isRunning.set(false)
        isWsConnected.set(false)
        reconnectJob?.cancel()
        restFallbackJob?.cancel()
        watchdogJob?.cancel()
        sessionTimerJob?.cancel()
        closeActiveSocketQuietly()
        clearFeedLostWarningIfNeeded()
        alarmController.stopAlarm()
        AppState.clearActiveAlarm()
        AppState.setMonitoringStopped()
        notificationManager.cancel(NOTIFICATION_ID_ALARM)

        if (autoStopped) {
            postSessionAutoStopNotification()
        }

        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isRunning.set(false)
        isWsConnected.set(false)
        closeActiveSocketQuietly()
        alarmController.stopAlarm()

        networkCallback?.let { cb ->
            try {
                connectivityManager?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {
            }
        }
        networkCallback = null

        wakeLock?.let { wl ->
            if (wl.isHeld) {
                try {
                    wl.release()
                } catch (_: Exception) {
                }
            }
        }
        wakeLock = null

        serviceScope.cancel()
        deltaClient.shutdown()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.goldalert.app.action.START"
        const val ACTION_STOP = "com.goldalert.app.action.STOP"
        const val ACTION_DISMISS_ALARM = "com.goldalert.app.action.DISMISS_ALARM"
        const val ACTION_TEST_ALARM = "com.goldalert.app.action.TEST_ALARM"

        private const val NOTIFICATION_ID_FOREGROUND = 1001
        internal const val NOTIFICATION_ID_ALARM = 1002
        private const val NOTIFICATION_ID_FEED_WARNING = 1003
        private const val NOTIFICATION_ID_SESSION_END = 1004

        private const val REQ_OPEN_APP = 2001
        private const val REQ_STOP_SERVICE = 2002
        private const val REQ_DISMISS_ALARM = 2003

        private const val FEED_RECONNECT_MS = 30_000L
        private const val FEED_LOST_WARNING_MS = 60_000L
        private const val WATCHDOG_POLL_MS = 2_000L
        private const val REST_FALLBACK_INTERVAL_MS = 5_000L
        private const val NOTIFICATION_THROTTLE_MS = 1_500L
        private const val SESSION_TIMEOUT_MS = 5L * 3_600_000L + 30L * 60_000L // 5.5 hours

        fun start(context: Context) {
            val intent = Intent(context, AlertService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AlertService::class.java).setAction(ACTION_STOP)
            try {
                context.startService(intent)
            } catch (_: Exception) {
                AppState.setMonitoringStopped()
            }
        }

        fun dismissAlarm(context: Context) {
            val intent = Intent(context, AlertService::class.java).setAction(ACTION_DISMISS_ALARM)
            try {
                context.startService(intent)
            } catch (_: Exception) {
                AppState.clearActiveAlarm()
            }
        }

        fun testAlarm(context: Context) {
            val intent = Intent(context, AlertService::class.java).setAction(ACTION_TEST_ALARM)
            try {
                context.startService(intent)
            } catch (_: Exception) {
                AlarmController(context.applicationContext).startAlarm(durationMs = 5_000L)
            }
        }
    }
}
