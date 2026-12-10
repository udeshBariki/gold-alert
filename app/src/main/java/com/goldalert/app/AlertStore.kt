package com.goldalert.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class AlertStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAlerts(): List<PriceAlert> {
        val raw = prefs.getString(KEY_ALERTS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val target = obj.optDouble("targetPrice", Double.NaN)
                    if (!target.isFinite() || target <= 0.0) continue
                    add(
                        PriceAlert(
                            id = obj.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                            targetPrice = target,
                            direction = AlertDirection.fromStored(obj.optString("direction")),
                            note = obj.optString("note", ""),
                            isTriggered = obj.optBoolean("isTriggered", false),
                            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                            triggeredAtMs = if (obj.has("triggeredAtMs") && !obj.isNull("triggeredAtMs")) {
                                obj.optLong("triggeredAtMs")
                            } else {
                                null
                            },
                            triggeredPrice = if (obj.has("triggeredPrice") && !obj.isNull("triggeredPrice")) {
                                obj.optDouble("triggeredPrice").takeIf { it.isFinite() }
                            } else {
                                null
                            }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAlerts(alerts: List<PriceAlert>) {
        val array = JSONArray()
        for (alert in alerts) {
            val obj = JSONObject().apply {
                put("id", alert.id)
                put("targetPrice", alert.targetPrice)
                put("direction", alert.direction.name)
                put("note", alert.note)
                put("isTriggered", alert.isTriggered)
                put("createdAtMs", alert.createdAtMs)
                if (alert.triggeredAtMs != null) put("triggeredAtMs", alert.triggeredAtMs)
                if (alert.triggeredPrice != null) put("triggeredPrice", alert.triggeredPrice)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_ALERTS, array.toString()).apply()
    }

    fun loadPriceBasis(): PriceBasis =
        PriceBasis.fromStored(prefs.getString(KEY_PRICE_BASIS, PriceBasis.LAST_TRADED.name))

    fun savePriceBasis(basis: PriceBasis) {
        prefs.edit().putString(KEY_PRICE_BASIS, basis.name).apply()
    }

    fun loadTelegramConfig(): TelegramConfig = TelegramConfig(
        botToken = prefs.getString(KEY_TELEGRAM_TOKEN, "").orEmpty(),
        chatId = prefs.getString(KEY_TELEGRAM_CHAT_ID, "").orEmpty()
    )

    fun saveTelegramConfig(config: TelegramConfig) {
        prefs.edit()
            .putString(KEY_TELEGRAM_TOKEN, config.botToken.trim())
            .putString(KEY_TELEGRAM_CHAT_ID, config.chatId.trim())
            .apply()
    }

    fun isFirstRunCompleted(): Boolean = prefs.getBoolean(KEY_FIRST_RUN_DONE, false)

    fun setFirstRunCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_FIRST_RUN_DONE, completed).apply()
    }

    companion object {
        private const val PREFS_NAME = "gold_alert_prefs"
        private const val KEY_ALERTS = "alerts_json"
        private const val KEY_PRICE_BASIS = "price_basis"
        private const val KEY_TELEGRAM_TOKEN = "telegram_bot_token"
        private const val KEY_TELEGRAM_CHAT_ID = "telegram_chat_id"
        private const val KEY_FIRST_RUN_DONE = "first_run_completed"
    }
}
