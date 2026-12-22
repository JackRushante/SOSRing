package com.lorenzomarci.sosring

import java.net.URI
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

enum class MapProviderChoice { OSM, ESRI, CUSTOM }

sealed interface MapSource {
    data object OpenStreetMap : MapSource
    data class Esri(val key: String) : MapSource
    data class CustomTiles(val template: String) : MapSource
    data class CustomStyle(val url: String) : MapSource
}

object MapSourcePolicy {
    private const val OSM_TILES = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
    private const val ESRI_STYLES = "https://basemapstyles-api.arcgis.com/arcgis/rest/services/styles/v2/styles/arcgis"
    private const val TILE_SIZE = 256
    private const val MAX_ZOOM = 19
    private val COORDINATES = listOf("{z}", "{x}", "{y}")
    private val SUBDOMAINS = listOf("a", "b", "c")

    fun resolve(choice: MapProviderChoice, esriKey: String, customUrl: String): MapSource = when (choice) {
        MapProviderChoice.OSM -> MapSource.OpenStreetMap
        MapProviderChoice.ESRI -> esri(esriKey) ?: MapSource.OpenStreetMap
        MapProviderChoice.CUSTOM -> custom(customUrl) ?: MapSource.OpenStreetMap
    }

    fun esri(key: String): MapSource.Esri? =
        key.trim().takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) }?.let(MapSource::Esri)

    fun custom(url: String): MapSource? {
        val text = url.trim()
        if (hostOf(text) == null) return null
        val found = COORDINATES.count(text::contains)
        return when (found) {
            COORDINATES.size -> MapSource.CustomTiles(text)
            0 -> MapSource.CustomStyle(text)
            else -> null
        }
    }

    fun hostOf(url: String): String? = runCatching {
        URI(url.replace(Regex("\\{[a-z]+\\}"), "a")).takeIf { it.scheme.equals("https", ignoreCase = true) }?.host
    }.getOrNull()?.ifBlank { null }

    fun styleUrl(source: MapSource, style: MapStyle): String? = when (source) {
        is MapSource.Esri -> "$ESRI_STYLES/${esriStyle(style)}?token=" + URLEncoder.encode(source.key, "UTF-8")
        is MapSource.CustomStyle -> source.url
        else -> null
    }

    fun tilesStyleJson(source: MapSource): String {
        val template = (source as? MapSource.CustomTiles)?.template ?: OSM_TILES
        val raster = JSONObject()
            .put("type", "raster")
            .put("tiles", JSONArray(expand(template)))
            .put("tileSize", TILE_SIZE)
            .put("maxzoom", MAX_ZOOM)
        return JSONObject()
            .put("version", 8)
            .put("sources", JSONObject().put("base", raster))
            .put("layers", JSONArray().put(JSONObject().put("id", "base").put("type", "raster").put("source", "base")))
            .toString()
    }

    private fun expand(template: String): List<String> {
        val plain = template.replace("{r}", "")
        return if ("{s}" in plain) SUBDOMAINS.map { plain.replace("{s}", it) } else listOf(plain)
    }

    private fun esriStyle(style: MapStyle): String = if (style == MapStyle.ROADS) "streets" else "imagery"
}
