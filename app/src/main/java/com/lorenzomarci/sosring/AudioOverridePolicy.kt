package com.lorenzomarci.sosring

import android.app.NotificationManager
import android.media.AudioManager

object AudioOverridePolicy {
    fun shouldOverride(
        ringerMode: Int,
        ringStreamVolume: Int,
        interruptionFilter: Int,
        respectDnd: Boolean
    ): Boolean {
        val ringerAudible = ringerMode == AudioManager.RINGER_MODE_NORMAL && ringStreamVolume > 0
        val dndAllowsAll = interruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
        if (respectDnd && !dndAllowsAll) return false
        return !ringerAudible || !dndAllowsAll
    }

    fun needsDndLift(interruptionFilter: Int, priorityAllowsAlarms: Boolean): Boolean =
        when (interruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL,
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> false
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> !priorityAllowsAlarms
            else -> true
        }
}
