package com.lorenzomarci.sosring

import java.util.concurrent.ConcurrentHashMap

object P2pSendClock {
    private val sentAt = ConcurrentHashMap<String, Long>()

    fun mark(number: String, nowMs: Long) {
        sentAt[PhoneUtils.normalize(number)] = nowMs
    }

    fun forget(number: String) {
        sentAt.remove(PhoneUtils.normalize(number))
    }

    fun waitMs(number: String, peerVersion: Int, nowMs: Long): Long =
        P2pRequestPolicy.waitBeforeResendMs(sentAt[PhoneUtils.normalize(number)], peerVersion, nowMs)

    fun followWaitMs(number: String, peerVersion: Int, nowMs: Long): Long =
        P2pRequestPolicy.waitBeforeFollowMs(sentAt[PhoneUtils.normalize(number)], peerVersion, nowMs)
}
