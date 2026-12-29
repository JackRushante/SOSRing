package com.lorenzomarci.sosring

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat

object EmergencyRinger {
    private const val TAG = "EmergencyRinger"
    private const val CHANNEL_ID = "sosring_emergency"
    private const val NOTIFICATION_ID = 2
    private val VIBRATION = longArrayOf(0, 500, 500)

    fun ring(context: Context, callerName: String) {
        val prefs = PrefsManager(context)
        val audio = context.getSystemService(AudioManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        val dndFilter = OverrideStatePolicy.dndFilter(
            prefs.respectDnd && prefs.overrideActive,
            prefs.savedDndFilter,
            notifications.currentInterruptionFilter
        )
        if (!AudioOverridePolicy.shouldOverride(
                audio.ringerMode,
                audio.getStreamVolume(AudioManager.STREAM_RING),
                dndFilter,
                prefs.respectDnd
            )
        ) return

        val currentFilter = notifications.currentInterruptionFilter
        val realFilter = OverrideStatePolicy.dndFilter(prefs.overrideActive, prefs.savedDndFilter, currentFilter)
        val liftDnd = notifications.isNotificationPolicyAccessGranted &&
            AlarmStream.blockedByDnd(notifications, currentFilter)
        val fresh = !prefs.overrideActive
        if (fresh) {
            prefs.savedAlarmVolume = AlarmStream.userVolume(audio)
            prefs.savedDndFilter = NotificationManager.INTERRUPTION_FILTER_ALL
            prefs.overrideActive = true
        }
        try {
            if (liftDnd) {
                prefs.savedDndFilter = currentFilter
                notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
            if (fresh && prefs.savedAlarmVolume == OverrideStatePolicy.UNKNOWN_VOLUME) {
                prefs.savedAlarmVolume = AlarmStream.unmuteAndReadUserVolume(audio)
            }
            val percent = if (prefs.callRampEnabled) prefs.callRamp.endPercent else prefs.volumePercent
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            audio.setStreamVolume(AudioManager.STREAM_ALARM, AlertVolumePolicy.targetStreamVolume(max, percent), 0)
            createChannel(context, notifications)
            notifications.notify(NOTIFICATION_ID, buildNotification(context, callerName))
            Log.w(TAG, "Service start denied: ringing through the system notification")
            val appContext = context.applicationContext
            CallScreen.bringUp(appContext, Handler(Looper.getMainLooper()), realFilter) {
                PrefsManager(appContext).overrideActive
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Cannot ring without the service: ${e.message}")
        }
    }

    fun stop(context: Context) {
        val prefs = PrefsManager(context)
        if (!prefs.overrideActive) return
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.cancel(NOTIFICATION_ID)
        try {
            AlarmStream.restore(context.getSystemService(AudioManager::class.java), prefs.savedAlarmVolume)
            if (notifications.isNotificationPolicyAccessGranted &&
                OverrideStatePolicy.shouldRestoreDnd(prefs.savedDndFilter)
            ) {
                notifications.setInterruptionFilter(prefs.savedDndFilter)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Cannot restore audio: ${e.message}")
        }
        prefs.overrideActive = false
    }

    private fun createChannel(context: Context, notifications: NotificationManager) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_emergency_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_emergency_channel_desc)
            setBypassDnd(true)
            enableVibration(true)
            vibrationPattern = VIBRATION
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }
        notifications.createNotificationChannel(channel)
    }

    private fun buildNotification(context: Context, callerName: String): Notification {
        val openIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_sos)
            .setContentTitle(context.getString(R.string.notif_emergency_title, callerName))
            .setContentText(context.getString(R.string.notif_emergency_text))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
            .apply { flags = flags or Notification.FLAG_INSISTENT }
    }
}
