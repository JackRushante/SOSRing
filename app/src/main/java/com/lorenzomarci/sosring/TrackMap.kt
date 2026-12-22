package com.lorenzomarci.sosring

import android.graphics.Bitmap
import android.os.Bundle
import android.view.View

enum class MapStyle { SATELLITE, ROADS, TERRAIN }

interface TrackMap {
    val view: View
    val styles: List<MapStyle>

    fun setMarker(marker: Bitmap) = Unit
    fun onCreate(state: Bundle?, onReady: () -> Unit)
    fun onStart()
    fun onResume()
    fun onPause()
    fun onStop()
    fun onDestroy()
    fun onLowMemory()
    fun onSaveInstanceState(state: Bundle)

    fun setStyle(style: MapStyle)
    fun setInsets(top: Int, bottom: Int)
    fun onAttributionChanged(listener: (CharSequence) -> Unit) = Unit
    fun onUserMoved(listener: () -> Unit)
    fun render(points: List<LocationPoint>)
    fun centerOn(lat: Double, lon: Double, firstFix: Boolean)
}
