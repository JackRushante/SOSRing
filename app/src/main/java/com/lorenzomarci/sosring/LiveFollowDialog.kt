package com.lorenzomarci.sosring

import android.content.Context
import android.view.LayoutInflater
import android.widget.NumberPicker
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object LiveFollowDialog {

    fun show(context: Context, contact: VipContact, onStarted: () -> Unit) {
        val activeNumber = Push.liveEngine()?.liveContactNumber
        if (activeNumber != null && activeNumber != contact.number) {
            Toast.makeText(context, R.string.live_track_already_active, Toast.LENGTH_LONG).show()
            return
        }
        val block = Push.locationBlock(context, contact) ?: Push.requestWait(context, contact, follow = true)
        if (block != null) {
            Toast.makeText(context, block, Toast.LENGTH_LONG).show()
            return
        }
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_live_track_duration, null)
        val picker = view.findViewById<NumberPicker>(R.id.npDuration)
        picker.minValue = LiveTrackingUiPolicy.MIN_DURATION_MINUTES
        picker.maxValue = LiveTrackingUiPolicy.MAX_DURATION_MINUTES
        picker.value = LiveTrackingUiPolicy.DEFAULT_DURATION_MINUTES
        picker.wrapSelectorWheel = false
        view.findViewById<TextView>(R.id.tvDurationLabel).setText(R.string.live_track_duration_label)
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.live_track_dialog_title)
            .setView(view)
            .setMessage(R.string.live_track_dialog_message)
            .setPositiveButton(android.R.string.ok) { _, _ -> start(context, contact, picker.value, onStarted) }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun start(context: Context, contact: VipContact, minutes: Int, onStarted: () -> Unit) {
        if (Push.startLiveTracking(context, contact, minutes)) {
            Toast.makeText(context, context.getString(R.string.live_track_started, minutes), Toast.LENGTH_SHORT).show()
            onStarted()
            return
        }
        val problem = if (Push.supportsServerConfig) {
            R.string.live_track_already_active
        } else {
            R.string.location_service_not_running
        }
        Toast.makeText(context, problem, Toast.LENGTH_LONG).show()
    }
}
