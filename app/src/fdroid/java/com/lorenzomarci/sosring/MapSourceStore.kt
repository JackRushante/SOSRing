package com.lorenzomarci.sosring

import android.content.Context

class MapSourceStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("sosring_map", Context.MODE_PRIVATE)

    var choice: MapProviderChoice
        get() = MapProviderChoice.entries.find { it.name == prefs.getString(KEY_CHOICE, null) } ?: MapProviderChoice.OSM
        set(value) = prefs.edit().putString(KEY_CHOICE, value.name).apply()

    var esriKey: String
        get() = secret(KEY_ESRI)
        set(value) = saveSecret(KEY_ESRI, value)

    var customUrl: String
        get() = secret(KEY_CUSTOM)
        set(value) = saveSecret(KEY_CUSTOM, value)

    fun source(): MapSource = MapSourcePolicy.resolve(choice, esriKey, customUrl)

    private fun secret(key: String): String = SecretStore.unwrap(prefs.getString(key, null)).orEmpty()

    private fun saveSecret(key: String, value: String) {
        val editor = prefs.edit()
        if (value.isBlank()) editor.remove(key) else editor.putString(key, SecretStore.wrap(value.trim()))
        editor.apply()
    }

    private companion object {
        const val KEY_CHOICE = "choice"
        const val KEY_ESRI = "esri_key"
        const val KEY_CUSTOM = "custom_url"
    }
}
