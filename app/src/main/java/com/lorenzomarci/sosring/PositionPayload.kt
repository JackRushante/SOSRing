package com.lorenzomarci.sosring

import org.json.JSONObject

object PositionPayload {
    const val VERSION = 2

    fun encode(position: KnownPosition, sessionId: String? = null): JSONObject = JSONObject().apply {
        sessionId?.let { put("session_id", it) }
        put("lat", position.lat)
        put("lon", position.lon)
        put("acc", position.accuracy.toDouble())
        put("fix", position.fixAtMs)
        put("v", position.version)
        position.speedKmh?.let { put("spd", it.toDouble()) }
        position.bearing?.let { put("brg", it.toDouble()) }
        position.battery?.let { put("bat", it) }
        if (position.charging) put("chg", true)
        if (!position.precise) put("quick", true)
    }

    fun decode(json: JSONObject, receivedAtMs: Long): KnownPosition? {
        val lat = json.optDouble("lat", Double.NaN)
        val lon = json.optDouble("lon", Double.NaN)
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        val fixAtMs = json.optLong("fix", 0L).takeIf { it > 0L } ?: receivedAtMs
        return KnownPosition(
            lat = lat,
            lon = lon,
            accuracy = json.optDouble("acc", 0.0).toFloat(),
            fixAtMs = minOf(fixAtMs, receivedAtMs),
            speedKmh = optionalFloat(json, "spd"),
            bearing = optionalFloat(json, "brg"),
            battery = json.optInt("bat", -1).takeIf { it in 0..100 },
            charging = json.optBoolean("chg", false),
            precise = !json.optBoolean("quick", false),
            version = json.optInt("v", 1)
        )
    }

    private fun optionalFloat(json: JSONObject, key: String): Float? =
        json.optDouble(key, Double.NaN).takeIf { it.isFinite() }?.toFloat()
}
