package com.lorenzomarci.sosring

import android.content.Context

object TrackMapProvider {
    fun create(context: Context): TrackMap = MapLibreTrackMap(context)
}
