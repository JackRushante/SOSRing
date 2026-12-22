package com.lorenzomarci.sosring

object RequestRatePolicy {
    const val QUICK_ANSWER_MAX_AGE_MS = 10 * 60_000L
    private const val UPDATED_PHONE_MS = 10_000L
    private const val OLD_PHONE_MS = 30_000L
    private const val TRANSIT_MARGIN_MS = 1_000L

    fun askIntervalMs(peerVersion: Int): Long =
        if (peerVersion >= PositionPayload.VERSION) UPDATED_PHONE_MS else OLD_PHONE_MS + TRANSIT_MARGIN_MS

    fun answerIntervalMs(requesterVersion: Int): Long =
        if (requesterVersion >= PositionPayload.VERSION) UPDATED_PHONE_MS - TRANSIT_MARGIN_MS else OLD_PHONE_MS

    fun allowsQuickAnswer(requesterVersion: Int, fixAgeMs: Long): Boolean =
        requesterVersion >= PositionPayload.VERSION && fixAgeMs in 0..QUICK_ANSWER_MAX_AGE_MS
}
