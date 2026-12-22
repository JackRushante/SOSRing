package com.lorenzomarci.sosring

import android.content.Context

object TrackMapProvider {
    fun create(context: Context): TrackMap = MapLibreTrackMap(context)

    fun settingsSummary(context: Context): String? {
        val source = MapSourceStore(context).source()
        return when (source) {
            is MapSource.Esri -> context.getString(R.string.map_provider_esri)
            is MapSource.CustomTiles -> MapSourcePolicy.hostOf(source.template)
            is MapSource.CustomStyle -> MapSourcePolicy.hostOf(source.url)
            MapSource.OpenStreetMap -> context.getString(R.string.map_provider_osm)
        }
    }

    fun openSettings(context: Context, onChanged: () -> Unit) = MapSettingsDialog.show(context, onChanged)
}
