package com.lorenzomarci.sosring

import android.app.NotificationManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallScreenPolicyTest {

    private fun request(
        attemptsMade: Int = 0,
        dndFilter: Int = NotificationManager.INTERRUPTION_FILTER_PRIORITY,
        screenWasOn: Boolean = false,
        screenOn: Boolean = screenWasOn,
        locked: Boolean = true
    ): Boolean = CallScreenPolicy.shouldRequest(attemptsMade, dndFilter, screenWasOn, screenOn, locked)

    @Test
    fun aDarkScreenDuringAnyDndAsksForTheCallScreen() {
        listOf(
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            NotificationManager.INTERRUPTION_FILTER_ALARMS,
            NotificationManager.INTERRUPTION_FILTER_NONE
        ).forEach {
            assertTrue(request(dndFilter = it))
            assertTrue(request(dndFilter = it, locked = false))
        }
    }

    @Test
    fun aLitLockScreenAsksForItToo() {
        assertTrue(request(screenWasOn = true, locked = true))
    }

    @Test
    fun aPhoneInUseIsLeftAlone() {
        assertFalse(request(screenWasOn = true, locked = false))
    }

    @Test
    fun withDndOffTheDialerIsLeftToItself() {
        val off = NotificationManager.INTERRUPTION_FILTER_ALL
        assertFalse(request(dndFilter = off))
        assertFalse(request(dndFilter = off, screenWasOn = true))
    }

    @Test
    fun noMoreRequestsOnceTheScreenHasLitUp() {
        assertFalse(request(attemptsMade = 1, screenWasOn = false, screenOn = true))
    }

    @Test
    fun aScreenTurnedOffByTheUserIsNotTurnedOnAgain() {
        assertFalse(request(attemptsMade = 1, screenWasOn = true, screenOn = false))
    }

    @Test
    fun theAttemptsAreBounded() {
        assertTrue(request(attemptsMade = CallScreenPolicy.MAX_ATTEMPTS - 1))
        assertFalse(request(attemptsMade = CallScreenPolicy.MAX_ATTEMPTS))
        assertTrue(CallScreenPolicy.MAX_ATTEMPTS * CallScreenPolicy.RETRY_DELAY_MS <= 2_100L)
    }
}
