package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamWatchdogPolicyTest {
    private val now = 1_800_000_000_000L

    @Test fun recentKeepalive_notStale() =
        assertFalse(StreamWatchdogPolicy.isStale(now - 45_000L, now))

    @Test fun exactlyAtThreshold_notStale() =
        assertFalse(StreamWatchdogPolicy.isStale(now - StreamWatchdogPolicy.STALE_AFTER_MS, now))

    @Test fun silentPastThreshold_stale() =
        assertTrue(StreamWatchdogPolicy.isStale(now - StreamWatchdogPolicy.STALE_AFTER_MS - 1, now))

    @Test fun neverActive_stale() =
        assertTrue(StreamWatchdogPolicy.isStale(0L, now))

    @Test fun checkIntervalLongerThanStaleWindow() =
        assertTrue(StreamWatchdogPolicy.CHECK_INTERVAL_MS > StreamWatchdogPolicy.STALE_AFTER_MS)

    @Test fun disconnectedStreamIsCheckedMoreOften() {
        assertEquals(15 * 60_000L, StreamWatchdogPolicy.nextCheckMs(connected = true))
        assertEquals(5 * 60_000L, StreamWatchdogPolicy.nextCheckMs(connected = false))
        assertTrue(StreamWatchdogPolicy.CHECK_DISCONNECTED_MS > StreamWatchdogPolicy.STALE_AFTER_MS)
    }
}
