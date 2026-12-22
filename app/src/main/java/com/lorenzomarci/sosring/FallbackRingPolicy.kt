package com.lorenzomarci.sosring

object FallbackRingPolicy {
    fun shouldRing(mode: CallAlertMode, sameCallerAgoMs: Long?, windowMs: Long): Boolean =
        mode != CallAlertMode.SECOND || isWithin(sameCallerAgoMs, windowMs)

    fun isWithin(agoMs: Long?, windowMs: Long): Boolean = agoMs != null && agoMs in 0 until windowMs

    fun firstCallAt(savedAtMs: Long?, nowMs: Long, windowMs: Long): Long =
        savedAtMs?.takeIf { isWithin(nowMs - it, windowMs) } ?: nowMs
}
