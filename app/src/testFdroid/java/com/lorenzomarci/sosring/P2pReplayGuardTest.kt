package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Test

class P2pReplayGuardTest {

    private val now = 1_000_000_000_000L

    @Test
    fun acceptsFreshMonotonicTimestamp() {
        assertEquals(
            FreshnessVerdict.ACCEPT,
            P2pFreshness.evaluate(
                ts = now,
                now = now,
                lastSeenTs = 0L,
                lastHonoredTs = 0L,
                minIntervalMs = 0L
            )
        )
    }

    @Test
    fun rejectsMissingTimestamp() {
        assertEquals(
            FreshnessVerdict.MISSING_TS,
            P2pFreshness.evaluate(
                ts = null,
                now = now,
                lastSeenTs = 0L,
                lastHonoredTs = 0L,
                minIntervalMs = 0L
            )
        )
    }

    @Test
    fun rejectsNonPositiveTimestamp() {
        assertEquals(
            FreshnessVerdict.MISSING_TS,
            P2pFreshness.evaluate(
                ts = 0L,
                now = now,
                lastSeenTs = 0L,
                lastHonoredTs = 0L,
                minIntervalMs = 0L
            )
        )
    }

    @Test
    fun rejectsTimestampOlderThanSkewWindow() {
        assertEquals(
            FreshnessVerdict.TOO_OLD,
            P2pFreshness.evaluate(
                ts = now - P2pFreshness.SKEW_WINDOW_MS - 1L,
                now = now,
                lastSeenTs = 0L,
                lastHonoredTs = 0L,
                minIntervalMs = 0L
            )
        )
    }

    @Test
    fun rejectsTimestampTooFarInFuture() {
        assertEquals(
            FreshnessVerdict.TOO_FUTURE,
            P2pFreshness.evaluate(
                ts = now + P2pFreshness.SKEW_WINDOW_MS + 1L,
                now = now,
                lastSeenTs = 0L,
                lastHonoredTs = 0L,
                minIntervalMs = 0L
            )
        )
    }

    @Test
    fun rejectsReplayOfLastSeenTimestamp() {
        assertEquals(
            FreshnessVerdict.NOT_MONOTONIC,
            P2pFreshness.evaluate(
                ts = now,
                now = now,
                lastSeenTs = now,
                lastHonoredTs = 0L,
                minIntervalMs = 0L
            )
        )
    }

    @Test
    fun rejectsTimestampOlderThanLastSeen() {
        assertEquals(
            FreshnessVerdict.NOT_MONOTONIC,
            P2pFreshness.evaluate(
                ts = now - 1L,
                now = now,
                lastSeenTs = now,
                lastHonoredTs = 0L,
                minIntervalMs = 0L
            )
        )
    }

    @Test
    fun rateLimitsRequestsWithinMinInterval() {
        assertEquals(
            FreshnessVerdict.RATE_LIMITED,
            P2pFreshness.evaluate(
                ts = now + 1L,
                now = now,
                lastSeenTs = now - 100L,
                lastHonoredTs = now - (INTERVAL_MS - 1L),
                minIntervalMs = INTERVAL_MS
            )
        )
    }

    @Test
    fun allowsRequestAfterMinInterval() {
        assertEquals(
            FreshnessVerdict.ACCEPT,
            P2pFreshness.evaluate(
                ts = now + 1L,
                now = now,
                lastSeenTs = now - 100L,
                lastHonoredTs = now - INTERVAL_MS,
                minIntervalMs = INTERVAL_MS
            )
        )
    }

    @Test
    fun rateLimitNotAppliedToResponses() {
        assertEquals(
            FreshnessVerdict.ACCEPT,
            P2pFreshness.evaluate(
                ts = now + 1L,
                now = now,
                lastSeenTs = now - 100L,
                lastHonoredTs = now - 1L,
                minIntervalMs = 0L
            )
        )
    }

    @Test
    fun clockSetBackDoesNotBlockRequestsForever() {
        assertEquals(
            FreshnessVerdict.ACCEPT,
            P2pFreshness.evaluate(now, now, 0L, now + 3_600_000L, INTERVAL_MS)
        )
    }

    private companion object {
        const val INTERVAL_MS = 30_000L
    }
}
