package com.goldalert.app

import java.util.Locale
import java.util.UUID

enum class PriceBasis(val label: String) {
    LAST_TRADED("Last traded"),
    MARK("Mark price");

    companion object {
        fun fromStored(value: String?): PriceBasis =
            entries.firstOrNull { it.name == value } ?: LAST_TRADED
    }
}

enum class ConnectionStatus(val label: String) {
    OFF("Off"),
    CONNECTING("Connecting"),
    LIVE("Live"),
    RECONNECTING("Reconnecting"),
    FEED_STALE("Feed stale")
}

enum class AlertDirection(val label: String) {
    ABOVE("Above"),
    BELOW("Below");

    companion object {
        fun fromStored(value: String?): AlertDirection =
            entries.firstOrNull { it.name == value } ?: ABOVE
    }
}

data class PriceAlert(
    val id: String = UUID.randomUUID().toString(),
    val targetPrice: Double,
    val direction: AlertDirection,
    val note: String = "",
    val isTriggered: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val triggeredAtMs: Long? = null,
    val triggeredPrice: Double? = null
)

data class TickerSnapshot(
    val symbol: String,
    val lastPrice: Double?,
    val markPrice: Double?,
    val receivedAtMs: Long
) {
    fun priceFor(basis: PriceBasis): Double? = when (basis) {
        PriceBasis.LAST_TRADED -> lastPrice
        PriceBasis.MARK -> markPrice
    }
}

data class TelegramConfig(
    val botToken: String = "",
    val chatId: String = ""
) {
    val isConfigured: Boolean
        get() = botToken.isNotBlank() && chatId.isNotBlank()
}

data class ActiveAlarm(
    val alert: PriceAlert,
    val hitPrice: Double,
    val basis: PriceBasis,
    val triggeredAtMs: Long
)

data class UiState(
    val isMonitoring: Boolean = false,
    val connectionStatus: ConnectionStatus = ConnectionStatus.OFF,
    val ticker: TickerSnapshot? = null,
    val priceBasis: PriceBasis = PriceBasis.LAST_TRADED,
    val alerts: List<PriceAlert> = emptyList(),
    val activeAlarm: ActiveAlarm? = null,
    val telegramConfig: TelegramConfig = TelegramConfig(),
    val sessionStartedAtMs: Long? = null,
    val sessionEndsAtMs: Long? = null,
    val lastError: String? = null,
    val firstRunCompleted: Boolean = false
) {
    val activePrice: Double?
        get() = ticker?.priceFor(priceBasis)
}

object AlertEvaluator {
    data class EvaluationResult(
        val updatedAlerts: List<PriceAlert>,
        val newlyTriggered: List<PriceAlert>
    )

    /**
     * Automatically determines whether an alert triggers on an upward or downward crossing.
     * Returns null when the target equals the current price to prevent an immediate accidental ring.
     */
    fun detectDirection(targetPrice: Double, currentPrice: Double): AlertDirection? = when {
        targetPrice > currentPrice -> AlertDirection.ABOVE
        targetPrice < currentPrice -> AlertDirection.BELOW
        else -> null
    }

    /**
     * Evaluates waiting alerts against the latest price using >= and <= so fast price gaps
     * that jump across a level still trigger reliably. Already-triggered alerts are skipped.
     */
    fun evaluate(
        alerts: List<PriceAlert>,
        currentPrice: Double,
        nowMs: Long = System.currentTimeMillis()
    ): EvaluationResult {
        if (!currentPrice.isFinite() || currentPrice <= 0.0) {
            return EvaluationResult(alerts, emptyList())
        }

        val triggered = mutableListOf<PriceAlert>()
        val updated = alerts.map { alert ->
            if (alert.isTriggered) {
                alert
            } else {
                val hit = when (alert.direction) {
                    AlertDirection.ABOVE -> currentPrice >= alert.targetPrice
                    AlertDirection.BELOW -> currentPrice <= alert.targetPrice
                }
                if (hit) {
                    val fired = alert.copy(
                        isTriggered = true,
                        triggeredAtMs = nowMs,
                        triggeredPrice = currentPrice
                    )
                    triggered.add(fired)
                    fired
                } else {
                    alert
                }
            }
        }
        return EvaluationResult(updated, triggered)
    }

    fun formatPrice(price: Double): String = String.format(Locale.US, "%.2f", price)
}
