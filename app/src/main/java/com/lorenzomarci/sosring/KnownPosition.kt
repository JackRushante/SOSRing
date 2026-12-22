package com.lorenzomarci.sosring

data class KnownPosition(
    val lat: Double,
    val lon: Double,
    val accuracy: Float,
    val fixAtMs: Long,
    val speedKmh: Float? = null,
    val bearing: Float? = null,
    val battery: Int? = null,
    val charging: Boolean = false,
    val precise: Boolean = true,
    val version: Int = 1
)
