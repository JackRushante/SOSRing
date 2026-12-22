package com.lorenzomarci.sosring

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapSourcePolicyTest {

    private val tiles = "https://tiles.example.org/{z}/{x}/{y}.png"

    @Test
    fun incompleteChoicesFallBackToOpenStreetMap() {
        assertEquals(MapSource.OpenStreetMap, MapSourcePolicy.resolve(MapProviderChoice.OSM, "key", tiles))
        assertEquals(MapSource.OpenStreetMap, MapSourcePolicy.resolve(MapProviderChoice.ESRI, " ", tiles))
        assertEquals(MapSource.OpenStreetMap, MapSourcePolicy.resolve(MapProviderChoice.CUSTOM, "key", "nonsense"))
        assertEquals(MapSource.Esri("key"), MapSourcePolicy.resolve(MapProviderChoice.ESRI, " key ", ""))
    }

    @Test
    fun customAddressIsTilesOrStyleAndAlwaysHttps() {
        assertEquals(MapSource.CustomTiles(tiles), MapSourcePolicy.custom(" $tiles "))
        assertEquals(
            MapSource.CustomStyle("https://maps.example.org/style.json?key=1"),
            MapSourcePolicy.custom("https://maps.example.org/style.json?key=1")
        )
        assertNull(MapSourcePolicy.custom("http://tiles.example.org/{z}/{x}/{y}.png"))
        assertNull(MapSourcePolicy.custom("https://tiles.example.org/{z}/{x}.png"))
        assertNull(MapSourcePolicy.custom("file:///sdcard/style.json"))
        assertNull(MapSourcePolicy.custom("https://"))
        assertNull(MapSourcePolicy.custom(""))
    }

    @Test
    fun esriKeyIsEscapedInTheStyleAddress() {
        val url = MapSourcePolicy.styleUrl(MapSource.Esri("a+b&c"), MapStyle.SATELLITE)!!
        assertTrue(url.endsWith("/arcgis/imagery?token=a%2Bb%26c"))
        assertTrue(MapSourcePolicy.styleUrl(MapSource.Esri("k"), MapStyle.ROADS)!!.contains("/arcgis/streets?"))
        assertNull(MapSourcePolicy.styleUrl(MapSource.OpenStreetMap, MapStyle.ROADS))
    }

    @Test
    fun tileStyleExpandsSubdomainsAndKeepsTheAddressLiteral() {
        val style = MapSourcePolicy.tilesStyleJson(MapSource.CustomTiles("https://{s}.example.org/{z}/{x}/{y}{r}.png?q=\"x"))
        val list = JSONObject(style).getJSONObject("sources").getJSONObject("base").getJSONArray("tiles")
        assertEquals(3, list.length())
        assertEquals("https://a.example.org/{z}/{x}/{y}.png?q=\"x", list.getString(0))
        assertTrue(MapSourcePolicy.tilesStyleJson(MapSource.OpenStreetMap).contains("tile.openstreetmap.org"))
        assertFalse(style.contains("openstreetmap"))
    }

    @Test
    fun hostOfTemplateWithSubdomain() {
        assertEquals("tiles.example.org", MapSourcePolicy.hostOf(tiles))
        assertEquals("a.example.org", MapSourcePolicy.hostOf("https://{s}.example.org/{z}/{x}/{y}.png"))
    }
}
