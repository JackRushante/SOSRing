package com.lorenzomarci.sosring

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log

class PhoneStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
        CallMonitorService.getInstance()?.let { service ->
            if (state == TelephonyManager.EXTRA_STATE_RINGING) {
                intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)?.let(service::onRingingReported)
            }
            return
        }
        val prefs = PrefsManager(context)

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: return
                if (prefs.isServiceEnabled) onRinging(context, prefs, number)
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                prefs.clearUnansweredCall()
                onCallChanged(context, prefs)
            }
            TelephonyManager.EXTRA_STATE_IDLE -> onCallChanged(context, prefs)
        }
    }

    private fun onRinging(context: Context, prefs: PrefsManager, number: String) {
        Log.w(TAG, "Call received while the service was dead: restarting")
        try {
            CallMonitorService.startForCall(context, number)
            return
        } catch (e: Exception) {
            Log.e(TAG, "Service start denied: ${e.message}")
        }
        val contact = prefs.findVipContact(number)
        if (contact == null) {
            SavedContacts.nameToRing(context, prefs, number)?.let { EmergencyRinger.ring(context, it) }
            return
        }
        if (!AlertGatePolicy.allowsCall(prefs.isServiceEnabled, prefs.isMuted, prefs.isInQuietPeriod())) return
        val mode = contact.callAlertMode.takeUnless { it == CallAlertMode.INHERIT } ?: prefs.callAlertMode
        val now = System.currentTimeMillis()
        val windowMs = prefs.repeatCallWindowMinutes * 60_000L
        val savedAt = prefs.unansweredCallAt(contact.number)
        prefs.saveUnansweredCall(contact.number, FallbackRingPolicy.firstCallAt(savedAt, now, windowMs))
        if (FallbackRingPolicy.shouldRing(mode, savedAt?.let { now - it }, windowMs)) {
            EmergencyRinger.ring(context, contact.name)
        }
    }

    private fun onCallChanged(context: Context, prefs: PrefsManager) {
        EmergencyRinger.stop(context)
        if (!prefs.isServiceEnabled) return
        try {
            CallMonitorService.start(context)
        } catch (e: Exception) {
            Log.e(TAG, "Service start denied: ${e.message}")
        }
    }

    private companion object {
        const val TAG = "PhoneStateReceiver"
    }
}
