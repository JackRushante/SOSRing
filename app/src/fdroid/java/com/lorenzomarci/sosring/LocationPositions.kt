package com.lorenzomarci.sosring

import android.location.Location

private const val MPS_TO_KMH = 3.6f

fun Location.toKnownPosition(precise: Boolean = true) = KnownPosition(
    lat = latitude,
    lon = longitude,
    accuracy = accuracy,
    fixAtMs = time,
    speedKmh = if (hasSpeed()) speed * MPS_TO_KMH else null,
    bearing = if (hasBearing()) bearing else null,
    precise = precise,
    version = PositionPayload.VERSION
)
