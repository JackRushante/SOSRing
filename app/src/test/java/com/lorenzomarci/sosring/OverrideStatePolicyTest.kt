package com.lorenzomarci.sosring

import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverrideStatePolicyTest {

    @Test
    fun shouldRestoreWhenPersistedOverridingAndCallIsIdle() {
        assertTrue(OverrideStatePolicy.shouldRestoreOnStart(persistedOverriding = true, callStateIdle = true))
    }

    @Test
    fun shouldNotRestoreWhenCallIsStillActive() {
        assertFalse(OverrideStatePolicy.shouldRestoreOnStart(persistedOverriding = true, callStateIdle = false))
    }

    @Test
    fun shouldNotRestoreWhenNothingWasPersisted() {
        assertFalse(OverrideStatePolicy.shouldRestoreOnStart(persistedOverriding = false, callStateIdle = true))
        assertFalse(OverrideStatePolicy.shouldRestoreOnStart(persistedOverriding = false, callStateIdle = false))
    }

    @Test
    fun duringAnOverrideTheSavedFilterIsTheRealOne() {
        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            OverrideStatePolicy.dndFilter(
                overrideActive = true,
                savedFilter = NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                currentFilter = NotificationManager.INTERRUPTION_FILTER_ALL
            )
        )
    }

    @Test
    fun dndTurnedOnDuringAnOverrideCounts() {
        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            OverrideStatePolicy.dndFilter(
                overrideActive = true,
                savedFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
                currentFilter = NotificationManager.INTERRUPTION_FILTER_PRIORITY
            )
        )
    }

    @Test
    fun withoutAnOverrideTheSavedFilterIsIgnored() {
        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_ALL,
            OverrideStatePolicy.dndFilter(
                overrideActive = false,
                savedFilter = NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                currentFilter = NotificationManager.INTERRUPTION_FILTER_ALL
            )
        )
    }

    @Test
    fun restoreAlwaysPutsDndBackWhenTheOptionIsOff() {
        assertTrue(OverrideStatePolicy.shouldRestoreDnd(false, NotificationManager.INTERRUPTION_FILTER_ALL))
        assertTrue(OverrideStatePolicy.shouldRestoreDnd(false, NotificationManager.INTERRUPTION_FILTER_PRIORITY))
    }

    @Test
    fun restoreNeverTurnsOffADndItDidNotOverride() {
        assertFalse(OverrideStatePolicy.shouldRestoreDnd(true, NotificationManager.INTERRUPTION_FILTER_ALL))
        assertTrue(OverrideStatePolicy.shouldRestoreDnd(true, NotificationManager.INTERRUPTION_FILTER_PRIORITY))
    }
}
