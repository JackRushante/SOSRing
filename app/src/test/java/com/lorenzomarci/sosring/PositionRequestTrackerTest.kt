package com.lorenzomarci.sosring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionRequestTrackerTest {

    private val tracker = PositionRequestTracker()
    private val number = "+391"

    private fun phase(nowMs: Long) = tracker.current(number, nowMs).phase

    @Test fun quickAnswerKeepsWaitingForThePreciseOne() {
        tracker.start(number, 1_000L)
        tracker.received(number, isFinal = false)
        assertEquals(PositionRequestPhase.WAITING, phase(5_000L))
        tracker.received(number, isFinal = true)
        assertEquals(PositionRequestPhase.DONE, phase(6_000L))
    }

    @Test fun nobodyAnswersWithinAMinute() {
        tracker.start(number, 1_000L)
        assertEquals(PositionRequestPhase.WAITING, phase(60_999L))
        assertEquals(PositionRequestPhase.NO_ANSWER, phase(61_000L))
    }

    @Test fun quickAnswerAloneIsNotReportedAsNoAnswer() {
        tracker.start(number, 1_000L)
        tracker.received(number, isFinal = false)
        assertEquals(PositionRequestPhase.DONE, phase(61_000L))
        assertFalse(tracker.isUnanswered(number, 1_000L))
    }

    @Test fun lateAnswerStillCloses() {
        tracker.start(number, 1_000L)
        tracker.received(number, isFinal = true)
        assertEquals(PositionRequestPhase.DONE, phase(500_000L))
    }

    @Test fun failureCarriesTheReason() {
        tracker.start(number, 1_000L)
        tracker.failed(number, "location off")
        assertEquals("location off", tracker.current(number, 2_000L).message)
        assertEquals(PositionRequestPhase.FAILED, phase(2_000L))
    }

    @Test fun answersNobodyAskedForChangeNothing() {
        tracker.received(number, isFinal = true)
        tracker.failed(number, "x")
        assertEquals(PositionRequestPhase.IDLE, phase(1_000L))
    }

    @Test fun oldTimerDoesNotCloseANewerRequest() {
        tracker.start(number, 1_000L)
        tracker.start(number, 12_000L)
        assertFalse(tracker.isUnanswered(number, 1_000L))
        assertTrue(tracker.isUnanswered(number, 12_000L))
    }
}
