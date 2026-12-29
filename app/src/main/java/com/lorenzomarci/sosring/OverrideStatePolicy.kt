package com.lorenzomarci.sosring

import android.app.NotificationManager

object OverrideStatePolicy {
    const val UNKNOWN_VOLUME = -1

    fun volumeToSave(volume: Int, muted: Boolean, minVolume: Int): Int =
        if (muted || volume < minVolume) UNKNOWN_VOLUME else volume

    fun shouldRestoreVolume(savedVolume: Int, minVolume: Int): Boolean = savedVolume >= minVolume

    fun shouldRestoreOnStart(persistedOverriding: Boolean, callStateIdle: Boolean): Boolean {
        return persistedOverriding && callStateIdle
    }

    fun dndFilter(overrideActive: Boolean, savedFilter: Int, currentFilter: Int): Int =
        if (overrideActive && currentFilter == NotificationManager.INTERRUPTION_FILTER_ALL) savedFilter else currentFilter

    fun shouldRestoreDnd(respectDnd: Boolean, savedFilter: Int): Boolean =
        !respectDnd || savedFilter != NotificationManager.INTERRUPTION_FILTER_ALL
}
