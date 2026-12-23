package com.lorenzomarci.sosring

object SavedContactRingPolicy {
    fun shouldRing(
        enabled: Boolean,
        callsAllowed: Boolean,
        ringerMode: Int,
        interruptionFilter: Int
    ): Boolean = false
}
