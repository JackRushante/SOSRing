package com.lorenzomarci.sosring

import android.app.NotificationManager
import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedContactRingPolicyTest {
    private fun rings(
        enabled: Boolean = true,
        callsAllowed: Boolean = true,
        ringerMode: Int = AudioManager.RINGER_MODE_VIBRATE,
        interruptionFilter: Int = NotificationManager.INTERRUPTION_FILTER_ALL
    ) = SavedContactRingPolicy.shouldRing(enabled, callsAllowed, ringerMode, interruptionFilter)

    @Test fun ringsWhenThePhoneOnlyVibrates() = assertTrue(rings())

    @Test fun staysOffUntilTheOptionIsEnabled() = assertFalse(rings(enabled = false))

    @Test fun pauseQuietHoursAndStoppedServiceKeepThePhoneVibrating() = assertFalse(rings(callsAllowed = false))

    @Test fun silentPhoneStaysSilent() = assertFalse(rings(ringerMode = AudioManager.RINGER_MODE_SILENT))

    @Test fun audiblePhoneIsLeftToTheSystemRingtone() =
        assertFalse(rings(ringerMode = AudioManager.RINGER_MODE_NORMAL))

    @Test fun doNotDisturbIsNeverBypassed() {
        listOf(
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            NotificationManager.INTERRUPTION_FILTER_ALARMS,
            NotificationManager.INTERRUPTION_FILTER_NONE,
            NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        ).forEach { assertFalse(rings(interruptionFilter = it)) }
    }
}
