package com.lorenzomarci.sosring

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.View
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

class MapLibreTrackMap(context: Context) : TrackMap {

    private val mapView: MapView
    private var map: MapLibreMap? = null
    private var userMoved: () -> Unit = {}

    init {
        MapLibre.getInstance(context)
        mapView = MapView(context)
    }

    override val view: View get() = mapView
    override val styles = listOf(MapStyle.ROADS)
    override val attribution: Int = R.string.live_map_attribution

    override fun onCreate(state: Bundle?, onReady: () -> Unit) {
        mapView.onCreate(state)
        mapView.getMapAsync { loadedMap ->
            map = loadedMap
            loadedMap.uiSettings.isLogoEnabled = false
            loadedMap.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) userMoved()
            }
            loadedMap.setStyle(Style.Builder().fromJson(OSM_RASTER_STYLE_JSON)) { style ->
                setupLayers(style)
                onReady()
            }
        }
    }

    override fun onStart() = mapView.onStart()
    override fun onResume() = mapView.onResume()
    override fun onPause() = mapView.onPause()
    override fun onStop() = mapView.onStop()
    override fun onDestroy() = mapView.onDestroy()
    override fun onLowMemory() = mapView.onLowMemory()
    override fun onSaveInstanceState(state: Bundle) = mapView.onSaveInstanceState(state)

    override fun setStyle(style: MapStyle) = Unit
    override fun setInsets(top: Int, bottom: Int) = Unit

    override fun onUserMoved(listener: () -> Unit) {
        userMoved = listener
    }

    override fun render(points: List<LocationPoint>) {
        val style = map?.style ?: return
        val latest = points.lastOrNull()
        style.getSourceAs<GeoJsonSource>(PATH_SOURCE_ID)?.setGeoJson(pathOf(points))
        style.getSourceAs<GeoJsonSource>(LATEST_SOURCE_ID)?.setGeoJson(pointOf(latest))
        style.getSourceAs<GeoJsonSource>(START_SOURCE_ID)
            ?.setGeoJson(pointOf(if (points.size >= 2) points.first() else null))
        style.getSourceAs<GeoJsonSource>(ACCURACY_SOURCE_ID)?.setGeoJson(accuracyOf(latest))
    }

    override fun centerOn(lat: Double, lon: Double, firstFix: Boolean) {
        val currentMap = map ?: return
        val zoom = if (firstFix) FIRST_FIX_ZOOM else currentMap.cameraPosition.zoom
        currentMap.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(LatLng(lat, lon)).zoom(zoom).build()
            ),
            CAMERA_MS
        )
    }

    private fun setupLayers(style: Style) {
        val pathColor = Color.parseColor(PATH_COLOR)
        listOf(ACCURACY_SOURCE_ID, PATH_SOURCE_ID, START_SOURCE_ID, LATEST_SOURCE_ID).forEach {
            style.addSource(GeoJsonSource(it, emptyCollection()))
        }
        style.addLayer(
            FillLayer("live-accuracy-fill-layer", ACCURACY_SOURCE_ID)
                .withProperties(fillColor(pathColor), fillOpacity(0.15f))
        )
        style.addLayer(
            LineLayer("live-accuracy-line-layer", ACCURACY_SOURCE_ID)
                .withProperties(lineColor(pathColor), lineOpacity(0.45f), lineWidth(1f))
        )
        style.addLayer(
            LineLayer("live-path-layer", PATH_SOURCE_ID).withProperties(lineColor(pathColor), lineWidth(5f))
        )
        style.addLayer(
            CircleLayer("live-start-layer", START_SOURCE_ID).withProperties(
                circleRadius(5f), circleColor(Color.WHITE), circleStrokeColor(pathColor), circleStrokeWidth(3f)
            )
        )
        style.addLayer(
            CircleLayer("live-latest-layer", LATEST_SOURCE_ID).withProperties(
                circleRadius(8f), circleColor(Color.parseColor(LATEST_COLOR)),
                circleStrokeColor(Color.WHITE), circleStrokeWidth(3f)
            )
        )
    }

    private fun pathOf(points: List<LocationPoint>): FeatureCollection {
        if (points.size < 2) return emptyCollection()
        val line = LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) })
        return FeatureCollection.fromFeature(Feature.fromGeometry(line))
    }

    private fun pointOf(point: LocationPoint?): FeatureCollection {
        if (point == null) return emptyCollection()
        return FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(point.lon, point.lat)))
    }

    private fun accuracyOf(point: LocationPoint?): FeatureCollection {
        if (point == null) return emptyCollection()
        val ring = AccuracyCircle.ring(point.lat, point.lon, point.accuracy.toDouble())
        if (ring.isEmpty()) return emptyCollection()
        val vertices = ring.map { (lon, lat) -> Point.fromLngLat(lon, lat) }
        return FeatureCollection.fromFeature(Feature.fromGeometry(Polygon.fromLngLats(listOf(vertices))))
    }

    private fun emptyCollection(): FeatureCollection = FeatureCollection.fromFeatures(emptyArray())

    companion object {
        private const val FIRST_FIX_ZOOM = 16.0
        private const val CAMERA_MS = 650
        private const val PATH_COLOR = "#1565C0"
        private const val LATEST_COLOR = "#FF6D00"
        private const val PATH_SOURCE_ID = "live-path-source"
        private const val LATEST_SOURCE_ID = "live-latest-source"
        private const val START_SOURCE_ID = "live-start-source"
        private const val ACCURACY_SOURCE_ID = "live-accuracy-source"
        private const val OSM_RASTER_STYLE_JSON = """
            {
              "version": 8,
              "sources": {
                "osm": {
                  "type": "raster",
                  "tiles": ["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],
                  "tileSize": 256,
                  "attribution": "© OpenStreetMap contributors"
                }
              },
              "layers": [
                {
                  "id": "osm",
                  "type": "raster",
                  "source": "osm"
                }
              ]
            }
        """
    }
}
