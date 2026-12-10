package com.goldalert.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes

class GoldAlertApp : Application() {

    override fun onCreate() {
        super.onCreate()
        AppState.init(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return

        val monitoringChannel = NotificationChannel(
            CHANNEL_MONITORING,
            "Live Price Monitoring",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent status notification while Gold Alert watches XAUTUSD."
            setShowBadge(false)
        }

        // Alarm sound is driven explicitly by AlarmController on USAGE_ALARM so it loops and
        // respects our 60s auto-stop; the channel itself is silent but high-priority + DND bypass.
        val alarmChannel = NotificationChannel(
            CHANNEL_ALARM,
            "Price Level Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "High-priority alerts when a XAUTUSD price target is hit."
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        val feedWarningChannel = NotificationChannel(
            CHANNEL_FEED_WARNING,
            "Feed Lost Warnings",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Loud warning when no XAUTUSD price tick has arrived for 60 seconds."
            setSound(
                android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            setBypassDnd(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        val sessionChannel = NotificationChannel(
            CHANNEL_SESSION,
            "Session Auto-Stop",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifies you when monitoring automatically turns off after 5.5 hours."
        }

        manager.createNotificationChannels(
            listOf(monitoringChannel, alarmChannel, feedWarningChannel, sessionChannel)
        )
    }

    companion object {
        const val CHANNEL_MONITORING = "gold_alert_monitoring"
        const val CHANNEL_ALARM = "gold_alert_price_alarm"
        const val CHANNEL_FEED_WARNING = "gold_alert_feed_warning"
        const val CHANNEL_SESSION = "gold_alert_session_info"
    }
}
