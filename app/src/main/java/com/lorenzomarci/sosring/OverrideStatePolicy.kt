package com.lorenzomarci.sosring

import android.app.NotificationManager

object OverrideStatePolicy {
    fun shouldRestoreOnStart(persistedOverriding: Boolean, callStateIdle: Boolean): Boolean {
        return persistedOverriding && callStateIdle
    }

    fun dndFilter(overrideActive: Boolean, savedFilter: Int, currentFilter: Int): Int =
        if (overrideActive && currentFilter == NotificationManager.INTERRUPTION_FILTER_ALL) savedFilter else currentFilter

    fun shouldRestoreDnd(respectDnd: Boolean, savedFilter: Int): Boolean =
        !respectDnd || savedFilter != NotificationManager.INTERRUPTION_FILTER_ALL
}
