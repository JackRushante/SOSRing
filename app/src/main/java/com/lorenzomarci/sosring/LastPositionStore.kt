package com.lorenzomarci.sosring

import android.content.Context
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

class LastPositionStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun get(number: String): KnownPosition? {
        val key = keyOf(number)
        val position = cache[key] ?: load(key) ?: return null
        if (LocationFreshness.isFresh(position.fixAtMs, System.currentTimeMillis(), KEEP_MS)) return position
        remove(key)
        return null
    }

    private fun load(key: String): KnownPosition? {
        val json = SecretStore.unwrap(prefs.getString(key, null)) ?: return null
        val position = runCatching {
            PositionPayload.decode(JSONObject(json), System.currentTimeMillis())
        }.getOrNull() ?: return null
        cache[key] = position
        return position
    }

    fun save(number: String, position: KnownPosition) {
        val key = keyOf(number)
        cache[key] = position
        prefs.edit().putString(key, SecretStore.wrap(PositionPayload.encode(position).toString())).apply()
    }

    fun keepOnly(numbers: List<String>) {
        val kept = numbers.map(::keyOf).toSet()
        prefs.all.keys.filterNot(kept::contains).forEach(::remove)
    }

    private fun remove(key: String) {
        cache.remove(key)
        prefs.edit().remove(key).apply()
    }

    private fun keyOf(number: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(PhoneUtils.normalize(number).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val FILE = "sosring_positions"
        private const val KEEP_MS = 7 * 24 * 3_600_000L
        private val cache = ConcurrentHashMap<String, KnownPosition>()
    }
}
