package com.lorenzomarci.sosring

import java.util.concurrent.ConcurrentHashMap

enum class PositionRequestPhase { IDLE, WAITING, DONE, FAILED, NO_ANSWER }

data class PositionRequest(
    val phase: PositionRequestPhase,
    val sinceMs: Long = 0L,
    val message: String? = null,
    val quickAnswer: Boolean = false
)

open class PositionRequestTracker {
    private val requests = ConcurrentHashMap<String, PositionRequest>()

    fun start(number: String, nowMs: Long) {
        requests[number] = PositionRequest(PositionRequestPhase.WAITING, nowMs)
    }

    fun received(number: String, isFinal: Boolean) {
        if (isFinal) {
            finish(number, PositionRequestPhase.DONE, null)
        } else {
            requests.computeIfPresent(number) { _, request -> request.copy(quickAnswer = true) }
        }
    }

    fun failed(number: String, message: String) = finish(number, PositionRequestPhase.FAILED, message)

    fun notSent(number: String, message: String) {
        requests[number] = PositionRequest(PositionRequestPhase.FAILED, message = message)
    }

    fun current(number: String, nowMs: Long): PositionRequest {
        val request = requests[number] ?: return IDLE
        val expired = request.phase == PositionRequestPhase.WAITING && nowMs - request.sinceMs >= TIMEOUT_MS
        if (!expired) return request
        val outcome = if (request.quickAnswer) PositionRequestPhase.DONE else PositionRequestPhase.NO_ANSWER
        return request.copy(phase = outcome)
    }

    fun isUnanswered(number: String, startedAtMs: Long): Boolean {
        val request = requests[number] ?: return false
        return request.phase == PositionRequestPhase.WAITING &&
            request.sinceMs == startedAtMs && !request.quickAnswer
    }

    private fun finish(number: String, phase: PositionRequestPhase, message: String?) {
        requests.computeIfPresent(number) { _, request -> request.copy(phase = phase, message = message) }
    }

    companion object {
        const val TIMEOUT_MS = 60_000L
        private val IDLE = PositionRequest(PositionRequestPhase.IDLE)
    }
}

object PositionRequests : PositionRequestTracker() {
    @Volatile var visibleNumber: String? = null
    @Volatile var visibleSession: String? = null
}
