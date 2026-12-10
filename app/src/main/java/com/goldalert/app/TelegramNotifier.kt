package com.goldalert.app

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class TelegramNotifier(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    fun sendAlert(
        config: TelegramConfig,
        alert: PriceAlert,
        currentPrice: Double,
        basis: PriceBasis
    ): Result<Unit> {
        if (!config.isConfigured) return Result.success(Unit)
        val directionArrow = if (alert.direction == AlertDirection.ABOVE) "crossed ABOVE" else "dropped BELOW"
        val noteLine = if (alert.note.isNotBlank()) "\nNote: ${alert.note}" else ""
        val message = buildString {
            append("GOLD ALERT — XAUTUSD\n")
            append("Level ${AlertEvaluator.formatPrice(alert.targetPrice)} $directionArrow!\n")
            append("Current (${basis.label}): ${AlertEvaluator.formatPrice(currentPrice)}")
            append(noteLine)
        }
        return sendRawMessage(config, message)
    }

    fun sendTestMessage(config: TelegramConfig): Result<Unit> {
        if (!config.isConfigured) {
            return Result.failure(IllegalArgumentException("Enter both Bot Token and Chat ID first."))
        }
        return sendRawMessage(
            config,
            "Gold Alert test message — Telegram alerts are connected for XAUTUSD."
        )
    }

    private fun sendRawMessage(config: TelegramConfig, text: String): Result<Unit> {
        val url = "https://api.telegram.org/bot${config.botToken.trim()}/sendMessage"
        val bodyJson = JSONObject()
            .put("chat_id", config.chatId.trim())
            .put("text", text)
            .toString()

        val request = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    val errBody = response.body?.string().orEmpty()
                    Result.failure(IOException("Telegram HTTP ${response.code}: $errBody"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
