package com.goldalert.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thread-safe application state shared between AlertService (background threads) and MainActivity (UI).
 * Mutations and tick evaluations are synchronized so an alert can never fire twice for the same crossing.
 */
object AppState {

    private val lock = Any()
    private lateinit var store: AlertStore

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (::store.isInitialized) return
            store = AlertStore(context)
            _uiState.value = UiState(
                priceBasis = store.loadPriceBasis(),
                alerts = store.loadAlerts(),
                telegramConfig = store.loadTelegramConfig(),
                firstRunCompleted = store.isFirstRunCompleted()
            )
        }
    }

    fun setMonitoringStarted(startedAtMs: Long, endsAtMs: Long) {
        synchronized(lock) {
            _uiState.value = _uiState.value.copy(
                isMonitoring = true,
                connectionStatus = ConnectionStatus.CONNECTING,
                sessionStartedAtMs = startedAtMs,
                sessionEndsAtMs = endsAtMs,
                lastError = null
            )
        }
    }

    fun setMonitoringStopped() {
        synchronized(lock) {
            _uiState.value = _uiState.value.copy(
                isMonitoring = false,
                connectionStatus = ConnectionStatus.OFF,
                sessionStartedAtMs = null,
                sessionEndsAtMs = null,
                lastError = null
            )
        }
    }

    fun setConnectionStatus(status: ConnectionStatus, error: String? = null) {
        synchronized(lock) {
            _uiState.value = _uiState.value.copy(
                connectionStatus = status,
                lastError = error
            )
        }
    }

    /**
     * Updates the latest ticker and atomically marks any newly crossed waiting alerts as triggered.
     * Returns the list of alerts that transitioned from waiting -> triggered on this tick.
     */
    fun onPriceTick(snapshot: TickerSnapshot): List<PriceAlert> {
        synchronized(lock) {
            val current = _uiState.value
            val mergedTicker = TickerSnapshot(
                symbol = snapshot.symbol,
                lastPrice = snapshot.lastPrice ?: current.ticker?.lastPrice,
                markPrice = snapshot.markPrice ?: current.ticker?.markPrice,
                receivedAtMs = snapshot.receivedAtMs
            )
            val evaluatedPrice = mergedTicker.priceFor(current.priceBasis)
            val result = if (evaluatedPrice != null) {
                AlertEvaluator.evaluate(current.alerts, evaluatedPrice, snapshot.receivedAtMs)
            } else {
                AlertEvaluator.EvaluationResult(current.alerts, emptyList())
            }

            if (result.newlyTriggered.isNotEmpty() && ::store.isInitialized) {
                store.saveAlerts(result.updatedAlerts)
            }

            val nextAlarm = if (result.newlyTriggered.isNotEmpty() && evaluatedPrice != null) {
                ActiveAlarm(
                    alert = result.newlyTriggered.last(),
                    hitPrice = evaluatedPrice,
                    basis = current.priceBasis,
                    triggeredAtMs = snapshot.receivedAtMs
                )
            } else {
                current.activeAlarm
            }

            _uiState.value = current.copy(
                ticker = mergedTicker,
                alerts = result.updatedAlerts,
                activeAlarm = nextAlarm,
                lastError = null
            )
            return result.newlyTriggered
        }
    }

    fun setPriceBasis(basis: PriceBasis) {
        synchronized(lock) {
            if (::store.isInitialized) store.savePriceBasis(basis)
            _uiState.value = _uiState.value.copy(priceBasis = basis)
        }
    }

    /**
     * Adds an alert using the current live price to infer ABOVE vs BELOW direction.
     * Returns an error message string if validation fails, or null on success.
     */
    fun addAlert(targetPrice: Double, note: String): String? {
        synchronized(lock) {
            if (!targetPrice.isFinite() || targetPrice <= 0.0) {
                return "Enter a valid price above 0."
            }
            val current = _uiState.value
            val currentPrice = current.activePrice
                ?: return "Current XAUTUSD price is unknown. Turn monitoring ON or wait for the live price first."

            val direction = AlertEvaluator.detectDirection(targetPrice, currentPrice)
                ?: return "Target equals current price (${AlertEvaluator.formatPrice(currentPrice)}). Enter a level above or below."

            val alert = PriceAlert(
                targetPrice = targetPrice,
                direction = direction,
                note = note.trim()
            )
            val updated = listOf(alert) + current.alerts
            if (::store.isInitialized) store.saveAlerts(updated)
            _uiState.value = current.copy(alerts = updated)
            return null
        }
    }

    fun deleteAlert(id: String) {
        synchronized(lock) {
            val current = _uiState.value
            val updated = current.alerts.filterNot { it.id == id }
            if (::store.isInitialized) store.saveAlerts(updated)
            _uiState.value = current.copy(alerts = updated)
        }
    }

    /**
     * Resets a triggered alert back to waiting. If a live price is available, updates direction
     * relative to current price so re-arming behaves predictably even if price moved past it.
     */
    fun rearmAlert(id: String): String? {
        synchronized(lock) {
            val current = _uiState.value
            val existing = current.alerts.firstOrNull { it.id == id } ?: return "Alert not found."
            val currentPrice = current.activePrice
            val nextDirection = if (currentPrice != null) {
                AlertEvaluator.detectDirection(existing.targetPrice, currentPrice)
                    ?: return "Price is currently right at ${AlertEvaluator.formatPrice(existing.targetPrice)}. Wait for price to move away before re-arming."
            } else {
                existing.direction
            }

            val updated = current.alerts.map { alert ->
                if (alert.id == id) {
                    alert.copy(
                        direction = nextDirection,
                        isTriggered = false,
                        triggeredAtMs = null,
                        triggeredPrice = null
                    )
                } else {
                    alert
                }
            }
            if (::store.isInitialized) store.saveAlerts(updated)
            _uiState.value = current.copy(alerts = updated)
            return null
        }
    }

    fun clearActiveAlarm() {
        synchronized(lock) {
            _uiState.value = _uiState.value.copy(activeAlarm = null)
        }
    }

    fun saveTelegramConfig(config: TelegramConfig) {
        synchronized(lock) {
            if (::store.isInitialized) store.saveTelegramConfig(config)
            _uiState.value = _uiState.value.copy(telegramConfig = config)
        }
    }

    fun markFirstRunCompleted() {
        synchronized(lock) {
            if (::store.isInitialized) store.setFirstRunCompleted(true)
            _uiState.value = _uiState.value.copy(firstRunCompleted = true)
        }
    }
}
