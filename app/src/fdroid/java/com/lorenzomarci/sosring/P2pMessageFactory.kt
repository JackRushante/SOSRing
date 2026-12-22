package com.lorenzomarci.sosring

import org.json.JSONObject

object P2pMessageFactory {

    const val TYPE_LOC_REQUEST = "pos_req"
    const val TYPE_LOC_RESPONSE = "pos_res"
    const val TYPE_LOC_ERROR = "pos_err"
    const val TYPE_LIVE_START = "liv_beg"
    const val TYPE_LIVE_POINT = "liv_pos"
    const val TYPE_LIVE_UPDATE = "liv_upd"
    const val TYPE_LIVE_STOP = "liv_end"
    const val MIN_LIVE_INTERVAL_SEC = 5
    private const val MAX_LIVE_INTERVAL_SEC = 60
    const val TYPE_ENDPOINT_UPDATE = "ep_upd"

    fun locRequest(now: Long = System.currentTimeMillis()): ByteArray =
        JSONObject().apply {
            put("type", TYPE_LOC_REQUEST)
            put("v", PositionPayload.VERSION)
            put("ts", now)
        }.toString().toByteArray(Charsets.UTF_8)

    fun locResponse(position: KnownPosition, now: Long = System.currentTimeMillis()): ByteArray =
        PositionPayload.encode(position).apply {
            put("type", TYPE_LOC_RESPONSE)
            put("ts", now)
        }.toString().toByteArray(Charsets.UTF_8)

    /**
     * The asked phone could not answer; [reason] is a [LocationUnavailableReason] code. A live
     * session refusal carries its [sessionId]; versions before 2.26 ignore the extra field.
     */
    fun locError(reason: String, sessionId: String? = null, now: Long = System.currentTimeMillis()): ByteArray =
        JSONObject().apply {
            put("type", TYPE_LOC_ERROR)
            put("why", reason)
            sessionId?.let { put("sid", it) }
            put("ts", now)
        }.toString().toByteArray(Charsets.UTF_8)

    /** Session id of a live-session error, null for a one-shot request error. */
    fun parseLocErrorSession(payload: ByteArray): String? = try {
        val json = JSONObject(String(payload, Charsets.UTF_8))
        if (json.optString("type") != TYPE_LOC_ERROR) null else json.optString("sid").ifBlank { null }
    } catch (e: Exception) {
        null
    }

    /** Tells paired peers the sender's new push address after its distributor re-registered. */
    fun endpointUpdate(endpoint: String, p256dh: String, auth: String, now: Long = System.currentTimeMillis()): ByteArray =
        JSONObject().apply {
            put("type", TYPE_ENDPOINT_UPDATE)
            put("e", endpoint)
            put("p", p256dh)
            put("a", auth)
            put("ts", now)
        }.toString().toByteArray(Charsets.UTF_8)

    data class EndpointUpdate(val endpoint: String, val p256dh: String, val auth: String)

    /** A web push address (http or https URL) and both keys, or null. */
    fun parseEndpointUpdate(payload: ByteArray): EndpointUpdate? = try {
        val json = JSONObject(String(payload, Charsets.UTF_8))
        val endpoint = json.optString("e")
        val p256dh = json.optString("p")
        val auth = json.optString("a")
        val webUrl = endpoint.startsWith("https://") || endpoint.startsWith("http://")
        if (json.optString("type") != TYPE_ENDPOINT_UPDATE || !webUrl ||
            p256dh.isBlank() || auth.isBlank()
        ) {
            null
        } else {
            EndpointUpdate(endpoint, p256dh, auth)
        }
    } catch (e: Exception) {
        null
    }

    /** The reason code of a location error, or null if the payload is something else. */
    fun parseLocError(payload: ByteArray): String? = try {
        val json = JSONObject(String(payload, Charsets.UTF_8))
        if (json.optString("type") != TYPE_LOC_ERROR) null else json.optString("why").ifBlank { null }
    } catch (e: Exception) {
        null
    }

    fun type(payload: ByteArray): String? = try {
        JSONObject(String(payload, Charsets.UTF_8)).optString("type", "").ifBlank { null }
    } catch (e: Exception) {
        null
    }

    fun timestamp(payload: ByteArray): Long? = try {
        val json = JSONObject(String(payload, Charsets.UTF_8))
        if (json.has("ts")) json.getLong("ts") else null
    } catch (e: Exception) {
        null
    }

    fun version(payload: ByteArray): Int = try {
        JSONObject(String(payload, Charsets.UTF_8)).optInt("v", 1)
    } catch (e: Exception) {
        1
    }

    fun parseLocResponse(payload: ByteArray, receivedAtMs: Long = System.currentTimeMillis()): KnownPosition? = try {
        val json = JSONObject(String(payload, Charsets.UTF_8))
        if (json.optString("type") != TYPE_LOC_RESPONSE) null else PositionPayload.decode(json, receivedAtMs)
    } catch (e: Exception) {
        null
    }

    fun liveStart(sessionId: String, durationMin: Int, intervalSec: Int, now: Long = System.currentTimeMillis()): ByteArray =
        JSONObject().apply {
            put("type", TYPE_LIVE_START)
            put("ts", now)
            put("sid", sessionId)
            put("dur", durationMin)
            put("int", intervalSec)
            put("v", PositionPayload.VERSION)
        }.toString().toByteArray(Charsets.UTF_8)

    fun livePoint(sessionId: String, position: KnownPosition, now: Long = System.currentTimeMillis()): ByteArray =
        PositionPayload.encode(position).apply {
            put("type", TYPE_LIVE_POINT)
            put("ts", now)
            put("sid", sessionId)
        }.toString().toByteArray(Charsets.UTF_8)

    fun liveUpdate(sessionId: String, intervalSec: Int, now: Long = System.currentTimeMillis()): ByteArray =
        JSONObject().apply {
            put("type", TYPE_LIVE_UPDATE)
            put("ts", now)
            put("sid", sessionId)
            put("int", intervalSec)
        }.toString().toByteArray(Charsets.UTF_8)

    fun liveStop(
        sessionId: String,
        byPerson: Boolean = false,
        now: Long = System.currentTimeMillis()
    ): ByteArray =
        JSONObject().apply {
            put("type", TYPE_LIVE_STOP)
            put("ts", now)
            put("sid", sessionId)
            if (byPerson) put("by_person", true)
        }.toString().toByteArray(Charsets.UTF_8)

    data class LiveStart(val sessionId: String, val durationMin: Int, val intervalSec: Int)
    data class LivePoint(val sessionId: String, val position: KnownPosition)
    data class LiveUpdate(val sessionId: String, val intervalSec: Int)
    data class LiveStop(val sessionId: String, val byPerson: Boolean)

    private fun intervalOf(json: JSONObject): Int =
        json.optInt("int", LiveIntervalPolicy.DEFAULT).coerceIn(MIN_LIVE_INTERVAL_SEC, MAX_LIVE_INTERVAL_SEC)

    fun parseLiveStart(payload: ByteArray): LiveStart? = try {
        val json = JSONObject(String(payload, Charsets.UTF_8))
        if (json.optString("type") != TYPE_LIVE_START) {
            null
        } else {
            val sid = json.optString("sid")
            if (sid.isBlank()) null
            else LiveStart(sid, json.optInt("dur", 15).coerceIn(1, 60), intervalOf(json))
        }
    } catch (e: Exception) {
        null
    }

    fun parseLivePoint(payload: ByteArray, receivedAtMs: Long = System.currentTimeMillis()): LivePoint? = try {
        val json = JSONObject(String(payload, Charsets.UTF_8))
        val sid = json.optString("sid")
        if (json.optString("type") != TYPE_LIVE_POINT || sid.isBlank()) {
            null
        } else {
            PositionPayload.decode(json, receivedAtMs)?.let { LivePoint(sid, it) }
        }
    } catch (e: Exception) {
        null
    }

    fun parseLiveUpdate(payload: ByteArray): LiveUpdate? = try {
        val json = JSONObject(String(payload, Charsets.UTF_8))
        val sid = json.optString("sid")
        if (json.optString("type") != TYPE_LIVE_UPDATE || sid.isBlank()) null else LiveUpdate(sid, intervalOf(json))
    } catch (e: Exception) {
        null
    }

    fun parseLiveStop(payload: ByteArray): LiveStop? = try {
        val json = JSONObject(String(payload, Charsets.UTF_8))
        if (json.optString("type") != TYPE_LIVE_STOP) {
            null
        } else {
            val sid = json.optString("sid")
            if (sid.isBlank()) null else LiveStop(sid, json.optBoolean("by_person", false))
        }
    } catch (e: Exception) {
        null
    }
}
