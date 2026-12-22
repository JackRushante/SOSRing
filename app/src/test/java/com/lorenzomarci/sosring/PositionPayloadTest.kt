package com.lorenzomarci.sosring

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionPayloadTest {

    private val now = 1_800_000_000_000L
    private val full = KnownPosition(
        lat = 37.5, lon = 15.25, accuracy = 12.5f, fixAtMs = now - 5_000L, speedKmh = 48.5f,
        bearing = 270f, battery = 64, charging = true, precise = false, version = PositionPayload.VERSION
    )

    @Test fun everyFieldSurvivesTheRoundTrip() {
        assertEquals(full, PositionPayload.decode(JSONObject(PositionPayload.encode(full).toString()), now))
    }

    @Test fun missingDetailsStayMissing() {
        val plain = KnownPosition(37.5, 15.25, 8f, now, version = PositionPayload.VERSION)
        val json = PositionPayload.encode(plain)
        listOf("spd", "brg", "bat", "chg", "quick", "session_id").forEach { assertFalse(it, json.has(it)) }
        assertEquals(plain, PositionPayload.decode(json, now))
    }

    @Test fun oldPhonesKeepReadingTheSameThreeFields() {
        val json = PositionPayload.encode(full, "session-1")
        assertEquals(37.5, json.getDouble("lat"), 0.0)
        assertEquals(15.25, json.getDouble("lon"), 0.0)
        assertEquals(12.5, json.getDouble("acc"), 0.0)
        assertEquals("session-1", json.getString("session_id"))
    }

    @Test fun answerOfAnOldPhoneIsFinalAndDatedOnArrival() {
        val position = PositionPayload.decode(JSONObject("""{"lat":37.5,"lon":15.25,"acc":9.0}"""), now)!!
        assertEquals(now, position.fixAtMs)
        assertEquals(1, position.version)
        assertTrue(position.precise)
        assertNull(position.battery)
        assertNull(position.speedKmh)
    }

    @Test fun fixFromAClockAheadIsNotInTheFuture() {
        val ahead = PositionPayload.encode(full.copy(fixAtMs = now + 90_000L))
        assertEquals(now, PositionPayload.decode(ahead, now)?.fixAtMs)
    }

    @Test fun impossiblePositionsAreRefused() {
        listOf("""{"lat":91.0,"lon":15.0}""", """{"lat":37.0,"lon":181.0}""", """{"lon":15.0}""", "{}").forEach {
            assertNull(it, PositionPayload.decode(JSONObject(it), now))
        }
    }

    @Test fun impossibleBatteryIsIgnored() {
        assertNull(PositionPayload.decode(JSONObject("""{"lat":1.0,"lon":1.0,"bat":140}"""), now)?.battery)
    }
}
