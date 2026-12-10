package com.goldalert.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertEngineTest {

    @Test
    fun detectDirection_distinguishesAboveBelowAndEqual() {
        assertEquals(AlertDirection.ABOVE, AlertEvaluator.detectDirection(3800.0, 3770.0))
        assertEquals(AlertDirection.BELOW, AlertEvaluator.detectDirection(3750.0, 3770.0))
        assertNull(AlertEvaluator.detectDirection(3770.0, 3770.0))
    }

    @Test
    fun evaluate_handlesExactTouchGapJumpAndNeverFiresTwice() {
        val alerts = listOf(
            PriceAlert(id = "a1", targetPrice = 3780.0, direction = AlertDirection.ABOVE, note = "Breakout"),
            PriceAlert(id = "a2", targetPrice = 3750.0, direction = AlertDirection.BELOW, note = "Support")
        )

        // Price jumps straight over 3780.0 to 3785.5
        val first = AlertEvaluator.evaluate(alerts, currentPrice = 3785.5, nowMs = 1_000L)
        assertEquals(1, first.newlyTriggered.size)
        assertEquals("a1", first.newlyTriggered.first().id)
        assertTrue(first.updatedAlerts.first { it.id == "a1" }.isTriggered)
        assertFalse(first.updatedAlerts.first { it.id == "a2" }.isTriggered)

        // Subsequent tick still above 3780.0 must NOT fire a1 again
        val second = AlertEvaluator.evaluate(first.updatedAlerts, currentPrice = 3790.0, nowMs = 2_000L)
        assertEquals(0, second.newlyTriggered.size)

        // Exact touch on below alert triggers a2
        val third = AlertEvaluator.evaluate(second.updatedAlerts, currentPrice = 3750.0, nowMs = 3_000L)
        assertEquals(1, third.newlyTriggered.size)
        assertEquals("a2", third.newlyTriggered.first().id)
    }

    @Test
    fun deltaParser_parsesLiveV2TickerRestAndIgnoresMalformed() {
        val wsFrame = """
            {"type":"v2/ticker","symbol":"XAUTUSD","close":3768.32,"mark_price":"3768.61665318","timestamp":1796874565408872}
        """.trimIndent()
        val parsed = DeltaClient.parseWebSocketMessage(wsFrame, nowMs = 5_000L)
        assertTrue(parsed is DeltaClient.ParsedMessage.Tick)
        val tick = (parsed as DeltaClient.ParsedMessage.Tick).snapshot
        assertEquals(3768.32, tick.lastPrice!!, 0.0001)
        assertEquals(3768.61665318, tick.markPrice!!, 0.0001)

        val restPayload = """
            {"success":true,"result":{"symbol":"XAUTUSD","close":3770.67,"mark_price":"3771.01542165"}}
        """.trimIndent()
        val restSnap = DeltaClient.parseRestResponse(restPayload, nowMs = 6_000L)
        assertNotNull(restSnap)
        assertEquals(3770.67, restSnap!!.lastPrice!!, 0.0001)
        assertEquals(3771.01542165, restSnap.markPrice!!, 0.0001)

        // Unrelated symbol and malformed JSON are safely ignored
        val otherSymbol = """{"type":"v2/ticker","symbol":"BTCUSD","close":90000.0,"mark_price":"90010.0"}"""
        assertEquals(DeltaClient.ParsedMessage.Ignore, DeltaClient.parseWebSocketMessage(otherSymbol))
        assertEquals(DeltaClient.ParsedMessage.Ignore, DeltaClient.parseWebSocketMessage("{not-json"))
        assertEquals(DeltaClient.ParsedMessage.Heartbeat, DeltaClient.parseWebSocketMessage("""{"type":"heartbeat"}"""))
    }
}
