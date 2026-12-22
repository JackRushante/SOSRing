package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pMessageFactoryTest {

    @Test
    fun locRequest_hasLocRequestType() {
        assertEquals("pos_req", P2pMessageFactory.type(P2pMessageFactory.locRequest()))
    }

    @Test
    fun locError_roundTrip() {
        val bytes = P2pMessageFactory.locError(LocationUnavailableReason.LOCATION_OFF.code)

        assertEquals("pos_err", P2pMessageFactory.type(bytes))
        assertEquals("location_off", P2pMessageFactory.parseLocError(bytes))
    }

    @Test
    fun parseLocError_rejectsOtherTypesAndBlankReason() {
        assertNull(P2pMessageFactory.parseLocError(P2pMessageFactory.locRequest()))
        assertNull(P2pMessageFactory.parseLocError(P2pMessageFactory.locError("")))
        assertNull(P2pMessageFactory.parseLocError("not json".toByteArray()))
    }

    @Test
    fun locResponse_roundTrip() {
        val bytes = P2pMessageFactory.locResponse(at(45.123456, 11.654321, 12.0f))

        assertEquals("pos_res", P2pMessageFactory.type(bytes))
        val parsed = P2pMessageFactory.parseLocResponse(bytes)!!
        assertEquals(45.123456, parsed.lat, 1e-9)
        assertEquals(11.654321, parsed.lon, 1e-9)
        assertEquals(12f, parsed.accuracy)
    }

    @Test
    fun type_returnsNullOnGarbage() {
        assertNull(P2pMessageFactory.type("not json".toByteArray()))
    }

    @Test
    fun parseLocResponse_rejectsWrongType() {
        assertNull(P2pMessageFactory.parseLocResponse(P2pMessageFactory.locRequest()))
    }

    @Test
    fun locRequest_carriesTimestamp() {
        assertEquals(123456789L, P2pMessageFactory.timestamp(P2pMessageFactory.locRequest(123456789L)))
    }

    @Test
    fun locResponse_carriesTimestamp() {
        val bytes = P2pMessageFactory.locResponse(at(1.0, 2.0, 3.0f), 987654321L)
        assertEquals(987654321L, P2pMessageFactory.timestamp(bytes))
    }

    @Test
    fun timestamp_returnsNullWhenAbsent() {
        assertNull(P2pMessageFactory.timestamp("{\"type\":\"pos_req\"}".toByteArray()))
    }

    @Test
    fun parseLocResponse_rejectsOutOfRangeLatitude() {
        assertNull(P2pMessageFactory.parseLocResponse(P2pMessageFactory.locResponse(at(91.0, 0.0, 1.0f))))
    }

    @Test
    fun parseLocResponse_rejectsOutOfRangeLongitude() {
        assertNull(P2pMessageFactory.parseLocResponse(P2pMessageFactory.locResponse(at(0.0, 181.0, 1.0f))))
    }

    @Test
    fun parseLocResponse_acceptsBoundaryCoordinates() {
        val parsed = P2pMessageFactory.parseLocResponse(P2pMessageFactory.locResponse(at(-90.0, 180.0, 5.0f)))!!
        assertEquals(-90.0, parsed.lat, 1e-9)
        assertEquals(180.0, parsed.lon, 1e-9)
    }

    @Test
    fun liveStart_roundTrip() {
        val bytes = P2pMessageFactory.liveStart("sid-1", 15, 10, 111L)
        assertEquals("liv_beg", P2pMessageFactory.type(bytes))
        assertEquals(111L, P2pMessageFactory.timestamp(bytes))
        val parsed = P2pMessageFactory.parseLiveStart(bytes)!!
        assertEquals("sid-1", parsed.sessionId)
        assertEquals(15, parsed.durationMin)
        assertEquals(10, parsed.intervalSec)
    }

    @Test
    fun parseLiveStart_coercesOutOfRange() {
        val parsed = P2pMessageFactory.parseLiveStart(P2pMessageFactory.liveStart("s", 999, 1))!!
        assertEquals(60, parsed.durationMin)
        assertEquals(5, parsed.intervalSec)
    }

    @Test
    fun parseLiveStart_rejectsBlankSession() {
        assertNull(P2pMessageFactory.parseLiveStart(P2pMessageFactory.liveStart("", 15, 10)))
    }

    @Test
    fun livePoint_roundTrip() {
        val bytes = P2pMessageFactory.livePoint("sid-2", at(45.5, 11.2, 8.0f), 222L)
        assertEquals("liv_pos", P2pMessageFactory.type(bytes))
        assertEquals(222L, P2pMessageFactory.timestamp(bytes))
        val parsed = P2pMessageFactory.parseLivePoint(bytes)!!
        assertEquals("sid-2", parsed.sessionId)
        assertEquals(45.5, parsed.position.lat, 1e-9)
        assertEquals(11.2, parsed.position.lon, 1e-9)
        assertEquals(8f, parsed.position.accuracy)
    }

    @Test
    fun parseLivePoint_rejectsOutOfRange() {
        assertNull(P2pMessageFactory.parseLivePoint(P2pMessageFactory.livePoint("s", at(91.0, 0.0, 1.0f))))
        assertNull(P2pMessageFactory.parseLivePoint(P2pMessageFactory.livePoint("s", at(0.0, 181.0, 1.0f))))
    }

    @Test
    fun parseLivePoint_rejectsBlankSession() {
        assertNull(P2pMessageFactory.parseLivePoint(P2pMessageFactory.livePoint("", at(1.0, 2.0, 1.0f))))
    }

    @Test
    fun liveStop_roundTrip() {
        val bytes = P2pMessageFactory.liveStop("sid-3", now = 333L)
        assertEquals("liv_end", P2pMessageFactory.type(bytes))
        assertEquals(333L, P2pMessageFactory.timestamp(bytes))
        assertEquals("sid-3", P2pMessageFactory.parseLiveStop(bytes)!!.sessionId)
    }

    @Test
    fun parseLiveStop_rejectsWrongType() {
        assertNull(P2pMessageFactory.parseLiveStop(P2pMessageFactory.locRequest()))
    }

    @Test
    fun locResponse_carriesFixTimeAndQuickFlagButNoBattery() {
        val sent = at(1.0, 2.0, 3f).copy(fixAtMs = 5_000L, speedKmh = 40f, precise = false)
        val bytes = P2pMessageFactory.locResponse(sent, 9_000L)
        assertEquals(sent, P2pMessageFactory.parseLocResponse(bytes, 9_500L))
        assertFalse(String(bytes).contains("\"bat\""))
    }

    @Test
    fun answersOfOlderVersionsAreStillUnderstood() {
        val old = """{"type":"pos_res","lat":45.0,"lon":11.0,"acc":12.5,"ts":7000}"""
        val parsed = P2pMessageFactory.parseLocResponse(old.toByteArray(), 8_000L)!!
        assertEquals(1, parsed.version)
        assertEquals(8_000L, parsed.fixAtMs)
        assertTrue(parsed.precise)
        assertEquals(1, P2pMessageFactory.version("""{"type":"pos_req","ts":1}""".toByteArray()))
        assertEquals(2, P2pMessageFactory.version(P2pMessageFactory.locRequest()))
    }

    @Test
    fun liveUpdate_roundTripNeverBelowFiveSeconds() {
        assertEquals(
            P2pMessageFactory.LiveUpdate("s", 30),
            P2pMessageFactory.parseLiveUpdate(P2pMessageFactory.liveUpdate("s", 30))
        )
        assertEquals(5, P2pMessageFactory.parseLiveUpdate(P2pMessageFactory.liveUpdate("s", 1))!!.intervalSec)
        assertNull(P2pMessageFactory.parseLiveUpdate(P2pMessageFactory.liveUpdate("", 10)))
        assertNull(P2pMessageFactory.parseLiveUpdate(P2pMessageFactory.liveStop("s")))
    }

    @Test
    fun liveStop_saysWhenThePersonStoppedIt() {
        assertTrue(P2pMessageFactory.parseLiveStop(P2pMessageFactory.liveStop("s", byPerson = true))!!.byPerson)
        assertFalse(P2pMessageFactory.parseLiveStop(P2pMessageFactory.liveStop("s"))!!.byPerson)
    }

    private fun at(lat: Double, lon: Double, accuracy: Float) =
        KnownPosition(lat, lon, accuracy, fixAtMs = 1L, version = PositionPayload.VERSION)
}
