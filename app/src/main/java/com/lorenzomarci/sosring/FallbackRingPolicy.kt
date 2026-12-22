package com.lorenzomarci.sosring

object FallbackRingPolicy {
    fun shouldRing(mode: CallAlertMode, sameCallerAgoMs: Long?, windowMs: Long): Boolean =
        mode != CallAlertMode.SECOND || (sameCallerAgoMs != null && sameCallerAgoMs in 0 until windowMs)
}
