package com.lorenzomarci.sosring

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log

/**
 * Watchdog su AlarmManager (elapsed realtime, conta anche il deep sleep):
 * riavvia il servizio se il processo e stato ucciso senza riavvio, riavvia il
 * motore push e riapre lo stream se tace. I retry interni usano Handler
 * uptime-based, che col telefono in deep sleep si fermano.
 */
class PushWatchdog : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CHECK) return
        val prefs = PrefsManager(context)
        if (!prefs.isServiceEnabled && !Push.canStart(context)) return

        if (prefs.isServiceEnabled && CallMonitorService.getInstance() == null) {
            Log.w(TAG, "Service not running: restarting")
            try {
                CallMonitorService.start(context)
            } catch (e: Exception) {
                // Avvio FGS da background negato (ottimizzazione batteria attiva).
                Log.e(TAG, "Service restart denied: ${e.message}")
            }
        }
        if (Push.canStart(context)) {
            Push.start(context)
            Push.engine()?.checkStream(System.currentTimeMillis())
        }
        schedule(context)
    }

    companion object {
        private const val TAG = "PushWatchdog"
        const val ACTION_CHECK = "com.lorenzomarci.sosring.PUSH_WATCHDOG"

        fun schedule(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + StreamWatchdogPolicy.CHECK_INTERVAL_MS,
                pendingIntent(context)
            )
        }

        private fun pendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, PushWatchdog::class.java).apply { action = ACTION_CHECK }
            return PendingIntent.getBroadcast(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
