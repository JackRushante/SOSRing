package com.lorenzomarci.sosring

import android.app.NotificationManager
import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioOverridePolicyTest {

    private val DEFAULT_VOLUME = 7

    @Test
    fun shouldOverrideWhenRingerNormalButDndEnabled() {
        assertTrue(
            AudioOverridePolicy.shouldOverride(
                ringerMode = AudioManager.RINGER_MODE_NORMAL,
                ringStreamVolume = DEFAULT_VOLUME,
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                respectDnd = false
            )
        )
    }

    @Test
    fun shouldSkipWhenRingerNormalVolumePositiveAndDndAll() {
        assertFalse(
            AudioOverridePolicy.shouldOverride(
                ringerMode = AudioManager.RINGER_MODE_NORMAL,
                ringStreamVolume = DEFAULT_VOLUME,
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
                respectDnd = false
            )
        )
    }

    @Test
    fun shouldOverrideSilentAndVibrateRegardlessOfDndFilter() {
        assertTrue(
            AudioOverridePolicy.shouldOverride(
                ringerMode = AudioManager.RINGER_MODE_SILENT,
                ringStreamVolume = DEFAULT_VOLUME,
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
                respectDnd = false
            )
        )
        assertTrue(
            AudioOverridePolicy.shouldOverride(
                ringerMode = AudioManager.RINGER_MODE_VIBRATE,
                ringStreamVolume = DEFAULT_VOLUME,
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
                respectDnd = false
            )
        )
    }

    @Test
    fun shouldOverrideWhenRingerNormalButVolumeZero() {
        assertTrue(
            AudioOverridePolicy.shouldOverride(
                ringerMode = AudioManager.RINGER_MODE_NORMAL,
                ringStreamVolume = 0,
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
                respectDnd = false
            )
        )
    }

    @Test
    fun shouldOverrideWhenDndFilterUnknown() {
        assertTrue(
            AudioOverridePolicy.shouldOverride(
                ringerMode = AudioManager.RINGER_MODE_NORMAL,
                ringStreamVolume = DEFAULT_VOLUME,
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_UNKNOWN,
                respectDnd = false
            )
        )
    }

    @Test
    fun respectingDndKeepsThePhoneSilentInEveryRingerMode() {
        listOf(
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            NotificationManager.INTERRUPTION_FILTER_ALARMS,
            NotificationManager.INTERRUPTION_FILTER_NONE,
            NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        ).forEach { filter ->
            listOf(
                AudioManager.RINGER_MODE_SILENT,
                AudioManager.RINGER_MODE_VIBRATE,
                AudioManager.RINGER_MODE_NORMAL
            ).forEach { mode ->
                assertFalse(AudioOverridePolicy.shouldOverride(mode, DEFAULT_VOLUME, filter, respectDnd = true))
                assertFalse(AudioOverridePolicy.shouldOverride(mode, 0, filter, respectDnd = true))
            }
        }
    }

    @Test
    fun respectingDndStillOverridesAQuietPhoneWhileDndIsOff() {
        val all = NotificationManager.INTERRUPTION_FILTER_ALL
        assertTrue(AudioOverridePolicy.shouldOverride(AudioManager.RINGER_MODE_SILENT, 0, all, respectDnd = true))
        assertTrue(AudioOverridePolicy.shouldOverride(AudioManager.RINGER_MODE_VIBRATE, 0, all, respectDnd = true))
        assertTrue(AudioOverridePolicy.shouldOverride(AudioManager.RINGER_MODE_NORMAL, 0, all, respectDnd = true))
    }

    @Test
    fun respectingDndLeavesAnAudiblePhoneAlone() {
        assertFalse(
            AudioOverridePolicy.shouldOverride(
                AudioManager.RINGER_MODE_NORMAL,
                DEFAULT_VOLUME,
                NotificationManager.INTERRUPTION_FILTER_ALL,
                respectDnd = true
            )
        )
    }

    @Test
    fun dndIsLeftAloneWhenAlarmsAlreadyGetThrough() {
        val all = NotificationManager.INTERRUPTION_FILTER_ALL
        val alarms = NotificationManager.INTERRUPTION_FILTER_ALARMS
        val priority = NotificationManager.INTERRUPTION_FILTER_PRIORITY
        assertFalse(AudioOverridePolicy.needsDndLift(all, priorityAllowsAlarms = false))
        assertFalse(AudioOverridePolicy.needsDndLift(alarms, priorityAllowsAlarms = false))
        assertFalse(AudioOverridePolicy.needsDndLift(priority, priorityAllowsAlarms = true))
    }

    @Test
    fun dndIsLiftedWhenItWouldSilenceAlarms() {
        val none = NotificationManager.INTERRUPTION_FILTER_NONE
        val priority = NotificationManager.INTERRUPTION_FILTER_PRIORITY
        val unknown = NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        assertTrue(AudioOverridePolicy.needsDndLift(none, priorityAllowsAlarms = true))
        assertTrue(AudioOverridePolicy.needsDndLift(priority, priorityAllowsAlarms = false))
        assertTrue(AudioOverridePolicy.needsDndLift(unknown, priorityAllowsAlarms = true))
    }
}
