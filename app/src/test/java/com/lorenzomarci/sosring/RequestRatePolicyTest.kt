package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestRatePolicyTest {

    @Test fun updatedPhonesCanBeAskedEveryTenSeconds() {
        assertEquals(10_000L, RequestRatePolicy.askIntervalMs(2))
        assertEquals(31_000L, RequestRatePolicy.askIntervalMs(1))
    }

    @Test fun aRequestSentOnTimeIsNeverRefused() {
        listOf(1, 2).forEach {
            assertTrue(RequestRatePolicy.askIntervalMs(it) > RequestRatePolicy.answerIntervalMs(it))
        }
    }

    @Test fun oldRequestersKeepTheirThirtySeconds() {
        assertEquals(30_000L, RequestRatePolicy.answerIntervalMs(1))
        assertEquals(30_000L, RequestRatePolicy.answerIntervalMs(0))
    }

    @Test fun quickAnswerOnlyToUpdatedPhonesAndUpToTenMinutes() {
        assertTrue(RequestRatePolicy.allowsQuickAnswer(2, 600_000L))
        assertFalse(RequestRatePolicy.allowsQuickAnswer(2, 600_001L))
        assertFalse(RequestRatePolicy.allowsQuickAnswer(2, -1L))
        assertFalse(RequestRatePolicy.allowsQuickAnswer(1, 1_000L))
    }
}
