package com.lorenzomarci.sosring

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log

class PhoneStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        if (CallMonitorService.getInstance() != null) return
        val prefs = PrefsManager(context)
        if (!prefs.isServiceEnabled) return

        when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: return
                onRinging(context, prefs, number)
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                prefs.clearFallbackCall()
                onCallChanged(context)
            }
            TelephonyManager.EXTRA_STATE_IDLE -> onCallChanged(context)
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
        val contact = prefs.findVipContact(number) ?: return
        if (!AlertGatePolicy.allowsCall(prefs.isServiceEnabled, prefs.isMuted, prefs.isInQuietPeriod())) return
        val mode = contact.callAlertMode.takeUnless { it == CallAlertMode.INHERIT } ?: prefs.callAlertMode
        val now = System.currentTimeMillis()
        val sameCallerAgoMs = prefs.fallbackCallAt(contact.number)?.let { now - it }
        prefs.saveFallbackCall(contact.number, now)
        if (FallbackRingPolicy.shouldRing(mode, sameCallerAgoMs, prefs.repeatCallWindowMinutes * 60_000L)) {
            EmergencyRinger.ring(context, contact)
        }
    }

    private fun onCallChanged(context: Context) {
        EmergencyRinger.stop(context)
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
