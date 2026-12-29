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
    fun aMutedAlarmStreamIsNeverTakenAsTheUsersVolume() {
        val unknown = OverrideStatePolicy.UNKNOWN_VOLUME
        assertEquals(unknown, OverrideStatePolicy.volumeToSave(volume = 0, muted = true, minVolume = 1))
        assertEquals(unknown, OverrideStatePolicy.volumeToSave(volume = 0, muted = false, minVolume = 1))
        assertEquals(unknown, OverrideStatePolicy.volumeToSave(volume = 0, muted = true, minVolume = 0))
        assertEquals(unknown, OverrideStatePolicy.volumeToSave(volume = 5, muted = true, minVolume = 1))
    }

    @Test
    fun aVolumeTheUserReallySetIsKeptEvenAtTheMinimum() {
        assertEquals(1, OverrideStatePolicy.volumeToSave(volume = 1, muted = false, minVolume = 1))
        assertEquals(0, OverrideStatePolicy.volumeToSave(volume = 0, muted = false, minVolume = 0))
        assertEquals(6, OverrideStatePolicy.volumeToSave(volume = 6, muted = false, minVolume = 1))
        assertTrue(OverrideStatePolicy.shouldRestoreVolume(savedVolume = 1, minVolume = 1))
        assertTrue(OverrideStatePolicy.shouldRestoreVolume(savedVolume = 0, minVolume = 0))
    }

    @Test
    fun aSavedVolumeThatCannotBeTheUsersIsNotRestored() {
        val unknown = OverrideStatePolicy.UNKNOWN_VOLUME
        assertFalse(OverrideStatePolicy.shouldRestoreVolume(savedVolume = unknown, minVolume = 1))
        assertFalse(OverrideStatePolicy.shouldRestoreVolume(savedVolume = unknown, minVolume = 0))
        assertFalse(OverrideStatePolicy.shouldRestoreVolume(savedVolume = 0, minVolume = 1))
    }

    @Test
    fun restorePutsBackOnlyADndTheAppLifted() {
        assertFalse(OverrideStatePolicy.shouldRestoreDnd(NotificationManager.INTERRUPTION_FILTER_ALL))
        assertTrue(OverrideStatePolicy.shouldRestoreDnd(NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        assertTrue(OverrideStatePolicy.shouldRestoreDnd(NotificationManager.INTERRUPTION_FILTER_ALARMS))
        assertTrue(OverrideStatePolicy.shouldRestoreDnd(NotificationManager.INTERRUPTION_FILTER_NONE))
    }
}
