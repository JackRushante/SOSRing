package com.lorenzomarci.sosring

enum class AgeUnit { NOW, SECONDS, MINUTES, HOURS, DAYS }

data class PositionAge(val value: Int, val unit: AgeUnit)

object PositionTextPolicy {
    private const val NOW_LIMIT_SECONDS = 10L

    fun age(fixAtMs: Long, nowMs: Long): PositionAge {
        val seconds = ((nowMs - fixAtMs) / 1_000L).coerceAtLeast(0L)
        return when {
            seconds < NOW_LIMIT_SECONDS -> PositionAge(0, AgeUnit.NOW)
            seconds < 60L -> PositionAge(seconds.toInt(), AgeUnit.SECONDS)
            seconds < 3_600L -> PositionAge((seconds / 60L).toInt(), AgeUnit.MINUTES)
            seconds < 86_400L -> PositionAge((seconds / 3_600L).toInt(), AgeUnit.HOURS)
            else -> PositionAge((seconds / 86_400L).toInt(), AgeUnit.DAYS)
        }
    }
}
