package com.lorenzomarci.sosring

object P2pRequestPolicy {
    const val FINAL_FIX_MAX_AGE_MS = 15_000L

    fun waitBeforeResendMs(lastSentAtMs: Long?, peerVersion: Int, nowMs: Long): Long {
        if (lastSentAtMs == null) return 0L
        val interval = RequestRatePolicy.askIntervalMs(peerVersion)
        val elapsed = nowMs - lastSentAtMs
        return if (elapsed in 0 until interval) interval - elapsed else 0L
    }

    fun waitBeforeFollowMs(lastSentAtMs: Long?, peerVersion: Int, nowMs: Long): Long =
        if (peerVersion >= PositionPayload.VERSION) 0L else waitBeforeResendMs(lastSentAtMs, peerVersion, nowMs)

    fun minIntervalMs(type: String?, requesterVersion: Int): Long = when (type) {
        P2pMessageFactory.TYPE_LOC_REQUEST -> RequestRatePolicy.answerIntervalMs(requesterVersion)
        P2pMessageFactory.TYPE_LIVE_START ->
            if (requesterVersion >= PositionPayload.VERSION) 0L else RequestRatePolicy.answerIntervalMs(requesterVersion)
        else -> 0L
    }

    fun quickAnswerHelps(requesterVersion: Int, fixAgeMs: Long, isAccurate: Boolean): Boolean =
        RequestRatePolicy.allowsQuickAnswer(requesterVersion, fixAgeMs) &&
            !(isAccurate && fixAgeMs <= FINAL_FIX_MAX_AGE_MS)

    fun finalFixMaxAgeMs(requesterVersion: Int): Long =
        if (requesterVersion >= PositionPayload.VERSION) FINAL_FIX_MAX_AGE_MS else LocationFreshness.MAX_AGE_MS
}
