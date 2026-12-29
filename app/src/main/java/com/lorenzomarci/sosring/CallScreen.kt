package com.lorenzomarci.sosring

import android.app.KeyguardManager
import android.content.Context
import android.os.Handler
import android.os.PowerManager
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log

object CallScreen {
    private const val TAG = "SOSRing"

    fun bringUp(context: Context, handler: Handler, dndFilter: Int, stillWanted: () -> Boolean) {
        val power = context.getSystemService(PowerManager::class.java)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val screenWasOn = power.isInteractive
        var attempts = 0
        handler.post(object : Runnable {
            @Suppress("DEPRECATION")
            override fun run() {
                if (!stillWanted() || !CallScreenPolicy.shouldRequest(
                        attempts, dndFilter, screenWasOn, power.isInteractive, keyguard.isKeyguardLocked
                    )
                ) return
                try {
                    val telephony = context.getSystemService(TelephonyManager::class.java)
                    if (telephony.callState != TelephonyManager.CALL_STATE_RINGING) return
                    context.getSystemService(TelecomManager::class.java).showInCallScreen(false)
                } catch (e: SecurityException) {
                    Log.w(TAG, "Not allowed to bring up the call screen: ${e.message}")
                    return
                } catch (e: Exception) {
                    Log.w(TAG, "Cannot bring up the call screen: ${e.message}")
                    return
                }
                attempts++
                Log.d(TAG, "Call screen requested, attempt $attempts (screen on: $screenWasOn)")
                handler.postDelayed(this, CallScreenPolicy.RETRY_DELAY_MS)
            }
        })
    }
}
