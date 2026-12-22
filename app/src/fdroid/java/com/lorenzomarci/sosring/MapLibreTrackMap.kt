package com.lorenzomarci.sosring

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.text.Html
import android.view.View
import android.widget.Toast
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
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

class MapLibreTrackMap(private val context: Context) : TrackMap {

    private val mapView: MapView
    private val chosen = MapSourceStore(context).source()
    private var map: MapLibreMap? = null
    private var active: MapSource = chosen
    private var mapStyle = PrefsManager(context).mapStyle
    private var loading = false
    private var points: List<LocationPoint> = emptyList()
    private var onReady: (() -> Unit)? = null
    private var userMoved: () -> Unit = {}
    private var attributionChanged: (CharSequence) -> Unit = {}

    init {
        MapLibre.getInstance(context)
        HttpRequestUtil.setLogEnabled(false)
        HttpRequestUtil.setPrintRequestUrlOnFailure(false)
        mapView = MapView(context)
    }

    override val view: View get() = mapView
    override val styles =
        if (chosen is MapSource.Esri) listOf(MapStyle.SATELLITE, MapStyle.ROADS) else listOf(MapStyle.ROADS)

    override fun onCreate(state: Bundle?, onReady: () -> Unit) {
        this.onReady = onReady
        mapView.onCreate(state)
        mapView.addOnDidFailLoadingMapListener { useOpenStreetMap() }
        mapView.addOnDidFinishLoadingMapListener { showAttribution() }
        mapView.getMapAsync { loadedMap ->
            map = loadedMap
            loadedMap.uiSettings.isLogoEnabled = false
            loadedMap.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) userMoved()
            }
            loadStyle()
        }
    }

    private fun loadStyle() {
        val currentMap = map ?: return
        val url = MapSourcePolicy.styleUrl(active, mapStyle)
        val builder = Style.Builder()
        if (url != null) builder.fromUri(url) else builder.fromJson(MapSourcePolicy.tilesStyleJson(active))
        loading = true
        currentMap.setStyle(builder) { style ->
            loading = false
            setupLayers(style)
            draw(style)
            showAttribution()
            onReady?.invoke()
            onReady = null
        }
    }

    private fun useOpenStreetMap() {
        if (!loading || active == MapSource.OpenStreetMap) return
        active = MapSource.OpenStreetMap
        Toast.makeText(context, R.string.map_provider_unavailable, Toast.LENGTH_LONG).show()
        loadStyle()
    }

    private fun showAttribution() {
        val owner = when (val source = active) {
            MapSource.OpenStreetMap -> context.getString(R.string.live_map_attribution)
            is MapSource.Esri -> context.getString(R.string.map_esri_attribution)
            is MapSource.CustomTiles -> MapSourcePolicy.hostOf(source.template)
            is MapSource.CustomStyle -> MapSourcePolicy.hostOf(source.url)
        }
        val credits = map?.style?.sources.orEmpty()
            .mapNotNull { it.attribution }
            .map { Html.fromHtml(it, Html.FROM_HTML_MODE_COMPACT).toString().trim() }
        attributionChanged((listOfNotNull(owner) + credits).filter(String::isNotEmpty).distinct().joinToString(" · "))
    }

    override fun onStart() = mapView.onStart()
    override fun onResume() = mapView.onResume()
    override fun onPause() = mapView.onPause()
    override fun onStop() = mapView.onStop()
    override fun onDestroy() = mapView.onDestroy()
    override fun onLowMemory() = mapView.onLowMemory()
    override fun onSaveInstanceState(state: Bundle) = mapView.onSaveInstanceState(state)

    override fun setStyle(style: MapStyle) {
        if (styles.size < 2 || style == mapStyle && active == chosen) return
        mapStyle = style
        active = chosen
        loadStyle()
    }

    override fun setInsets(top: Int, bottom: Int) = Unit

    override fun onUserMoved(listener: () -> Unit) {
        userMoved = listener
    }

    override fun onAttributionChanged(listener: (CharSequence) -> Unit) {
        attributionChanged = listener
    }

    override fun render(points: List<LocationPoint>) {
        this.points = points
        if (!loading) map?.style?.let(::draw)
    }

    private fun draw(style: Style) {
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
    }
}
