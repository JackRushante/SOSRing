package com.lorenzomarci.sosring

object LiveIntervalPolicy {
    const val FAST = 3
    const val DEFAULT = 10
    const val LIGHT = 30
    val OPTIONS = listOf(FAST, DEFAULT, LIGHT)
    private const val MAX_SECONDS = 60

    fun coerce(seconds: Int): Int = seconds.coerceIn(FAST, MAX_SECONDS)

    fun choice(seconds: Int): Int = if (seconds in OPTIONS) seconds else DEFAULT
}
