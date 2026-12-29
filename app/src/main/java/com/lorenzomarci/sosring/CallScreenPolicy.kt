package com.lorenzomarci.sosring

import android.app.NotificationManager

object CallScreenPolicy {
    const val RETRY_DELAY_MS = 700L
    const val MAX_ATTEMPTS = 3

    fun shouldRequest(
        attemptsMade: Int,
        dndFilter: Int,
        screenWasOn: Boolean,
        screenOn: Boolean,
        locked: Boolean
    ): Boolean =
        attemptsMade < MAX_ATTEMPTS &&
            dndFilter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            screenOn == screenWasOn &&
            (!screenOn || locked)
}
