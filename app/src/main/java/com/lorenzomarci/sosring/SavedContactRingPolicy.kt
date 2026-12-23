package com.lorenzomarci.sosring

import android.app.NotificationManager
import android.media.AudioManager

object SavedContactRingPolicy {
    fun shouldRing(
        enabled: Boolean,
        callsAllowed: Boolean,
        ringerMode: Int,
        interruptionFilter: Int
    ): Boolean = enabled && callsAllowed &&
        ringerMode == AudioManager.RINGER_MODE_VIBRATE &&
        interruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
}
