package com.goldalert.app

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * All Delta Exchange India endpoints, channel names, and JSON field names live in one place
 * so any future exchange schema change can be adjusted in seconds.
 *
 * Live verification note (Delta Exchange India):
 * - REST: GET https://api.india.delta.exchange/v2/tickers/XAUTUSD returns
 *   {"success":true,"result":{"symbol":"XAUTUSD","close":<number>,"mark_price":"<string>",...}}
 * - WebSocket: wss://socket.india.delta.exchange accepts unauthenticated "v2/ticker" subscriptions
 *   and streams full ticker objects with "symbol", "close" (number), and "mark_price" (string).
 *   (wss://public-socket.india.delta.exchange rejects "v2/ticker" with an invalid-channel error
 *   and only serves the compact "ticker" channel; parseWebSocketMessage handles both formats.)
 */
object DeltaApiConfig {
    const val SYMBOL = "XAUTUSD"

    const val WS_URL = "wss://socket.india.delta.exchange"
    const val REST_TICKER_URL = "https://api.india.delta.exchange/v2/tickers/$SYMBOL"

    const val WS_TYPE_SUBSCRIBE = "subscribe"
    const val WS_TYPE_ENABLE_HEARTBEAT = "enable_heartbeat"
    const val WS_TYPE_HEARTBEAT = "heartbeat"
    const val WS_TYPE_PONG = "pong"
    const val WS_CHANNEL_V2_TICKER = "v2/ticker"
    const val WS_CHANNEL_COMPACT_TICKER = "ticker"

    const val FIELD_SUCCESS = "success"
    const val FIELD_RESULT = "result"
    const val FIELD_TYPE = "type"
    const val FIELD_SYMBOL = "symbol"
    const val FIELD_CLOSE = "close"
    const val FIELD_MARK_PRICE = "mark_price"

    // Compact "ticker" fallback keys (used if WS_URL is switched to public-socket.india.delta.exchange)
    const val COMPACT_FIELD_DATA = "d"
    const val COMPACT_FIELD_SYMBOL = "s"
    const val COMPACT_FIELD_OHLC = "ohlc"
    const val COMPACT_FIELD_MARK = "m"
}

class DeltaClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) {
    sealed class WsEvent {
        data object Connected : WsEvent()
        data class Ticker(val snapshot: TickerSnapshot) : WsEvent()
        data object Heartbeat : WsEvent()
        data class Disconnected(val reason: String) : WsEvent()
    }

    /**
     * Fetches the latest XAUTUSD ticker via public India REST endpoint.
     * Used for immediate display on switch-on and as fallback while WebSocket reconnects.
     */
    fun fetchTickerRest(): Result<TickerSnapshot> {
        val request = Request.Builder()
            .url(DeltaApiConfig.REST_TICKER_URL)
            .header("Accept", "application/json")
            .get()
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(IOException("REST HTTP ${response.code}"))
                }
                val body = response.body?.string()
                    ?: return Result.failure(IOException("Empty REST body"))
                val snapshot = parseRestResponse(body)
                    ?: return Result.failure(IOException("Malformed ticker payload"))
                Result.success(snapshot)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Opens a live OkHttp WebSocket to Delta Exchange India and subscribes to XAUTUSD v2/ticker.
     */
    fun connectWebSocket(onEvent: (WsEvent) -> Unit): WebSocket {
        val request = Request.Builder()
            .url(DeltaApiConfig.WS_URL)
            .build()

        return httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(buildEnableHeartbeatPayload())
                webSocket.send(buildSubscribePayload())
                onEvent(WsEvent.Connected)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when (val parsed = parseWebSocketMessage(text)) {
                    is ParsedMessage.Tick -> onEvent(WsEvent.Ticker(parsed.snapshot))
                    is ParsedMessage.Heartbeat -> onEvent(WsEvent.Heartbeat)
                    ParsedMessage.Ignore -> Unit
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                onEvent(WsEvent.Disconnected("Closed ($code): $reason"))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                onEvent(WsEvent.Disconnected("Closed ($code): $reason"))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onEvent(WsEvent.Disconnected(t.message ?: "WebSocket failure"))
            }
        })
    }

    fun shutdown() {
        httpClient.dispatcher.executorService.shutdown()
        httpClient.connectionPool.evictAll()
    }

    sealed class ParsedMessage {
        data class Tick(val snapshot: TickerSnapshot) : ParsedMessage()
        data object Heartbeat : ParsedMessage()
        data object Ignore : ParsedMessage()
    }

    companion object {
        fun buildEnableHeartbeatPayload(): String =
            JSONObject().put(DeltaApiConfig.FIELD_TYPE, DeltaApiConfig.WS_TYPE_ENABLE_HEARTBEAT).toString()

        fun buildSubscribePayload(): String {
            val channel = JSONObject()
                .put("name", DeltaApiConfig.WS_CHANNEL_V2_TICKER)
                .put("symbols", JSONArray().put(DeltaApiConfig.SYMBOL))
            val payload = JSONObject().put("channels", JSONArray().put(channel))
            return JSONObject()
                .put(DeltaApiConfig.FIELD_TYPE, DeltaApiConfig.WS_TYPE_SUBSCRIBE)
                .put("payload", payload)
                .toString()
        }

        fun parseRestResponse(rawJson: String, nowMs: Long = System.currentTimeMillis()): TickerSnapshot? {
            return try {
                val root = JSONObject(rawJson)
                if (!root.optBoolean(DeltaApiConfig.FIELD_SUCCESS, false)) return null
                val result = root.optJSONObject(DeltaApiConfig.FIELD_RESULT) ?: return null
                val symbol = result.optString(DeltaApiConfig.FIELD_SYMBOL, "")
                if (symbol != DeltaApiConfig.SYMBOL) return null

                val close = readFiniteDouble(result, DeltaApiConfig.FIELD_CLOSE)
                val mark = readFiniteDouble(result, DeltaApiConfig.FIELD_MARK_PRICE)
                if (close == null && mark == null) return null

                TickerSnapshot(
                    symbol = symbol,
                    lastPrice = close,
                    markPrice = mark,
                    receivedAtMs = nowMs
                )
            } catch (_: Exception) {
                null
            }
        }

        fun parseWebSocketMessage(rawJson: String, nowMs: Long = System.currentTimeMillis()): ParsedMessage {
            return try {
                val obj = JSONObject(rawJson)
                val type = obj.optString(DeltaApiConfig.FIELD_TYPE, "")
                when (type) {
                    DeltaApiConfig.WS_TYPE_HEARTBEAT, DeltaApiConfig.WS_TYPE_PONG -> ParsedMessage.Heartbeat
                    DeltaApiConfig.WS_CHANNEL_V2_TICKER -> {
                        val symbol = obj.optString(DeltaApiConfig.FIELD_SYMBOL, "")
                        if (symbol != DeltaApiConfig.SYMBOL) return ParsedMessage.Ignore
                        val close = readFiniteDouble(obj, DeltaApiConfig.FIELD_CLOSE)
                        val mark = readFiniteDouble(obj, DeltaApiConfig.FIELD_MARK_PRICE)
                        if (close == null && mark == null) return ParsedMessage.Ignore
                        ParsedMessage.Tick(
                            TickerSnapshot(
                                symbol = symbol,
                                lastPrice = close,
                                markPrice = mark,
                                receivedAtMs = nowMs
                            )
                        )
                    }
                    DeltaApiConfig.WS_CHANNEL_COMPACT_TICKER -> {
                        val arr = obj.optJSONArray(DeltaApiConfig.COMPACT_FIELD_DATA) ?: return ParsedMessage.Ignore
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            if (item.optString(DeltaApiConfig.COMPACT_FIELD_SYMBOL) != DeltaApiConfig.SYMBOL) continue
                            val ohlc = item.optJSONArray(DeltaApiConfig.COMPACT_FIELD_OHLC)
                            val close = if (ohlc != null && ohlc.length() >= 4) {
                                ohlc.optString(3).toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
                            } else {
                                null
                            }
                            val mark = readFiniteDouble(item, DeltaApiConfig.COMPACT_FIELD_MARK)
                            if (close != null || mark != null) {
                                return ParsedMessage.Tick(
                                    TickerSnapshot(
                                        symbol = DeltaApiConfig.SYMBOL,
                                        lastPrice = close,
                                        markPrice = mark,
                                        receivedAtMs = nowMs
                                    )
                                )
                            }
                        }
                        ParsedMessage.Ignore
                    }
                    else -> ParsedMessage.Ignore
                }
            } catch (_: Exception) {
                ParsedMessage.Ignore
            }
        }

        // Delta returns "close" as a JSON number and "mark_price" as a JSON string.
        private fun readFiniteDouble(obj: JSONObject, key: String): Double? {
            if (!obj.has(key) || obj.isNull(key)) return null
            val raw = obj.opt(key) ?: return null
            val parsed = when (raw) {
                is Number -> raw.toDouble()
                is String -> raw.toDoubleOrNull()
                else -> null
            }
            return parsed?.takeIf { it.isFinite() && it > 0.0 }
        }
    }
}
