package com.lorenzomarci.sosring

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.content.pm.ServiceInfo
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class CallMonitorService : Service() {

    companion object {
        private const val TAG = "SOSRing"
        private const val CHANNEL_ID = "sosring_channel"
        private const val NOTIFICATION_ID = 1
        private const val OVERRIDE_CHANNEL_ID = "sosring_override"
        private const val OVERRIDE_NOTIFICATION_ID = 2
        private const val PERM_WARNING_NOTIFICATION_ID = 5
        private const val TASK_REMOVED_CHECK_MS = 3_000L
        private const val ACTION_CALL_RINGING = "com.lorenzomarci.sosring.CALL_RINGING"
        private const val ACTION_MESSAGE_ALERT = "com.lorenzomarci.sosring.MESSAGE_VIP_ALERT"
        private const val EXTRA_VIP_NUMBER = "vip_number"
        private const val MESSAGE_ALERT_TIMEOUT_MS = 15_000L
        private const val ALERT_GATE_CHECK_MS = 1_000L
        private const val OVERRIDE_VOLUME_POLL_MS = 250L
        private const val ACTION_TOGGLE_OVERRIDE_SILENCE = "com.lorenzomarci.sosring.TOGGLE_OVERRIDE_SILENCE"

        fun start(context: Context) {
            val intent = Intent(context, CallMonitorService::class.java)
            context.startForegroundService(intent)
        }

        fun startForCall(context: Context, number: String) {
            startedByCall = true
            try {
                context.startForegroundService(
                    Intent(context, CallMonitorService::class.java)
                        .setAction(ACTION_CALL_RINGING)
                        .putExtra(EXTRA_VIP_NUMBER, number)
                )
            } catch (e: Exception) {
                startedByCall = false
                throw e
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallMonitorService::class.java))
        }

        fun playMessageAlert(context: Context, number: String) {
            instance?.let {
                it.overrideMessageAlert(number)
                return
            }
            val intent = Intent(context, CallMonitorService::class.java).apply {
                action = ACTION_MESSAGE_ALERT
                putExtra(EXTRA_VIP_NUMBER, number)
            }
            context.startForegroundService(intent)
        }

        private var startedByCall = false
        private var instance: CallMonitorService? = null
        fun getInstance(): CallMonitorService? = instance
    }

    private lateinit var prefs: PrefsManager
    private lateinit var audioManager: AudioManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var repeatCalls: RepeatCallStore
    private val callPreferencesListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in setOf("service_enabled", "mute_until_timestamp", "quiet_rules", "vip_contacts",
                "call_alert_mode", "repeat_call_window_minutes", "escalate_call_volume", "volume_percent",
                PrefsManager.KEY_CALL_RAMP_ENABLED, PrefsManager.KEY_CALL_RAMP_START, PrefsManager.KEY_CALL_RAMP_END)) {
            repeatCalls.reset()
            if (!AlertGatePolicy.allowsCall(prefs.isServiceEnabled, prefs.isMuted, prefs.isInQuietPeriod())) {
                suspendActiveAlert()
            }
        }
    }

    val pushEngine: PushEngine? get() = Push.engine()

    private var updateChecker: UpdateChecker? = null
    private val updateHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val updateInterval = 12 * 60 * 60 * 1000L // 12 hours

    private var isOverriding = false
    private var overrideKind: OverrideKind? = null
    private var savedAlarmVolume = 0
    private var savedDndFilter = NotificationManager.INTERRUPTION_FILTER_ALL
    private val overrideHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var overrideSilenced = false
    private var overrideForSavedContact = false
    private var overrideGain = 1f
    private var overrideVolumeMonitor: Runnable? = null

    private var currentRingingNumber: String? = null

    private val phoneReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            // Android sends a second, numberless broadcast. Its delivery order is unspecified.
            if (!intent.hasExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)) return

            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

            val numberHash = number?.let {
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(it.toByteArray())
                    .joinToString("") { "%02x".format(it) }
                    .take(8)
            }
            Log.d(TAG, "Phone state: $state, hash: $numberHash")

            when (state) {
                TelephonyManager.EXTRA_STATE_RINGING -> handleRinging(number)
                TelephonyManager.EXTRA_STATE_IDLE -> {
                    repeatCalls.onIdle()
                    if (isOverriding && overrideKind == OverrideKind.CALL) {
                        Log.i(TAG, "Call ended. Restoring audio.")
                        restoreAudio()
                    }
                }
                TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                    repeatCalls.onAnswered()
                    if (isOverriding && overrideKind == OverrideKind.MESSAGE) restoreAudio()
                    // Call answered — stop ringtone/vibration, restore audio on IDLE
                    if (isOverriding && overrideKind == OverrideKind.CALL) {
                        Log.i(TAG, "Call answered. Stopping ringtone.")
                        stopRingtoneAndVibration()
                        notificationManager.cancel(OVERRIDE_NOTIFICATION_ID)
                    }
                }
            }
        }
    }

    fun onRingingReported(number: String) {
        if (callState() == TelephonyManager.CALL_STATE_RINGING) handleRinging(number)
    }

    private fun handleRinging(number: String?) {
        warnIfCriticalPermsMissing()
        val interruptionFilter = if (isOverriding && overrideKind == OverrideKind.MESSAGE) {
            OverrideStatePolicy.dndFilter(true, savedDndFilter, notificationManager.currentInterruptionFilter)
                .also { restoreAudio() }
        } else {
            notificationManager.currentInterruptionFilter
        }
        val vipContact = number?.let(::findVipContact)
        val decision = repeatCalls.onRinging(vipContact)
        if (vipContact != null) {
            if (decision?.shouldRing == true) {
                overrideAudio(vipContact.number, decision.volumePercent, interruptionFilter)
            }
            return
        }
        if (number != null && SavedContacts.nameToRing(this, prefs, number, interruptionFilter) != null &&
            repeatCalls.claimSavedContact()
        ) {
            overrideAudio(number, prefs.volumePercent, interruptionFilter, savedContact = true)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = PrefsManager(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        repeatCalls = RepeatCallStore(
            this,
            prefs,
            phoneBusy = !startedByCall && !isCallStateIdle(),
            phoneRinging = callState() == TelephonyManager.CALL_STATE_RINGING && audioManager.mode != AudioManager.MODE_IN_CALL
        )
        startedByCall = false
        prefs.registerChangeListener(callPreferencesListener)

        restoreStaleOverrideState()

        createNotificationChannels()
        startForeground(NOTIFICATION_ID, buildPersistentNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)

        val filter = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        registerReceiver(phoneReceiver, filter)

        // A call can end between the initial state snapshot and receiver registration.
        if (repeatCalls.busy && isCallStateIdle()) repeatCalls.onIdle()

        if (isOverriding && isCallStateIdle()) {
            Log.i(TAG, "Call went idle before receiver registration; restoring audio.")
            restoreAudio()
        }

        Log.i(TAG, "Service started. Monitoring ${prefs.getVipNumbers().size} VIP numbers.")

        if (Push.canStart(this)) {
            Push.start(this)
        }
        PushWatchdog.schedule(this)

        if (BuildConfig.UPDATE_URL.isNotBlank()) {
            updateChecker = UpdateChecker(this)
            scheduleUpdateCheck()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CALL_RINGING ->
                intent.getStringExtra(EXTRA_VIP_NUMBER)?.takeUnless { isCallStateIdle() }?.let(::handleRinging)
            ACTION_MESSAGE_ALERT ->
                intent.getStringExtra(EXTRA_VIP_NUMBER)?.let(::overrideMessageAlert)
            ACTION_TOGGLE_OVERRIDE_SILENCE -> toggleOverrideSilence()
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        PushWatchdog.schedule(this, TASK_REMOVED_CHECK_MS)
    }

    fun setLocationForegroundType(active: Boolean) {
        val hasLocation = androidx.core.content.ContextCompat.checkSelfPermission(
            this, android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val type = if (active && hasLocation) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        }
        try {
            startForeground(NOTIFICATION_ID, buildPersistentNotification(), type)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update FGS type: ${e.message}")
        }
    }

    private fun scheduleUpdateCheck() {
        updateHandler.postDelayed(object : Runnable {
            override fun run() {
                updateChecker?.checkAndNotify()
                if (instance != null) {
                    updateHandler.postDelayed(this, updateInterval)
                }
            }
        }, updateInterval)
    }

    override fun onDestroy() {
        prefs.unregisterChangeListener(callPreferencesListener)
        updateHandler.removeCallbacksAndMessages(null)
        overrideHandler.removeCallbacksAndMessages(null)
        Push.engine()?.stop()
        stopRingtoneAndVibration()
        if (isOverriding) restoreAudio()
        unregisterReceiver(phoneReceiver)
        Log.i(TAG, "Service stopped.")
        instance = null
        currentRingingNumber = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun restoreStaleOverrideState() {
        val persistedOverriding = prefs.overrideActive
        if (!persistedOverriding) return

        savedAlarmVolume = prefs.savedAlarmVolume
        savedDndFilter = prefs.savedDndFilter
        isOverriding = true
        overrideKind = OverrideKind.CALL

        if (OverrideStatePolicy.shouldRestoreOnStart(persistedOverriding, isCallStateIdle())) {
            Log.i(TAG, "Self-healing stale override state after process restart.")
            restoreAudio()
        } else {
            Log.i(TAG, "Call still active after process restart; deferring restore of stale override state.")
        }
    }

    private fun isCallStateIdle(): Boolean = callState() == TelephonyManager.CALL_STATE_IDLE

    @Suppress("DEPRECATION")
    private fun callState(): Int? {
        return try {
            (getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).callState
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot read call state: ${e.message}")
            null
        }
    }

    private fun warnIfCriticalPermsMissing() {
        if (!prefs.isServiceEnabled) return
        val callLogOk = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        val phoneStateOk = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val dndOk = notificationManager.isNotificationPolicyAccessGranted
        val missing = PermissionHealth.criticalMissing(callLogOk, phoneStateOk, dndOk)
        if (missing.isEmpty()) return
        val now = System.currentTimeMillis()
        if (!WarnThrottle.shouldWarn(prefs.lastPermWarningMs, now)) return
        prefs.lastPermWarningMs = now
        val openIntent = PendingIntent.getActivity(
            this, PERM_WARNING_NOTIFICATION_ID,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, OVERRIDE_CHANNEL_ID)
            .setContentTitle(getString(R.string.perm_revoked_notif_title))
            .setContentText(getString(R.string.perm_revoked_notif_text))
            .setSmallIcon(R.drawable.ic_notification_sos)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        try {
            notificationManager.notify(PERM_WARNING_NOTIFICATION_ID, notif)
        } catch (e: SecurityException) {
            Log.e(TAG, "Cannot post permission warning: ${e.message}")
        }
    }

    private fun findVipContact(incoming: String): VipContact? {
        return prefs.findVipContact(incoming)
    }

    @Suppress("DEPRECATION")
    private fun overrideAudio(
        number: String,
        volumePercent: Int,
        interruptionFilter: Int,
        savedContact: Boolean = false
    ) {
        val ramp = prefs.callRamp.takeIf { prefs.callRampEnabled }
        if (!beginAudioOverride(number, OverrideKind.CALL, ramp?.endPercent ?: volumePercent, interruptionFilter)) return
        overrideForSavedContact = savedContact

        startOverrideSound(ramp?.let(::buildRampCurve))
        startOverrideVolumeMonitor()

        if (!savedContact) startVibration()
        notificationManager.notify(OVERRIDE_NOTIFICATION_ID, buildOverrideNotification())
        CallScreen.bringUp(this, overrideHandler, interruptionFilter) {
            isOverriding && overrideKind == OverrideKind.CALL && !overrideSilenced
        }
    }

    private fun overrideMessageAlert(number: String) {
        if (repeatCalls.busy || !isCallStateIdle()) return
        if (!AlertGatePolicy.allowsMessage(
                monitoringEnabled = prefs.isServiceEnabled,
                paused = prefs.isMuted,
                quietHours = prefs.isInQuietPeriod(),
                messageSoundEnabled = prefs.messageSoundEnabled
            )
        ) return
        if (!beginAudioOverride(
                number,
                OverrideKind.MESSAGE,
                prefs.messageVolumePercent,
                notificationManager.currentInterruptionFilter
            )
        ) return

        val customUri = if (prefs.messageSoundType == PrefsManager.MESSAGE_SOUND_CONTACT) {
            ContactRingtoneHelper.getRingtoneUri(this, number)
        } else {
            null
        }
        val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val candidates = listOfNotNull(
            customUri?.let { it to "VIP contact sound" },
            defaultUri?.let { it to "default notification" },
            alarmUri?.let { it to "alarm" }
        )
        val finish = {
            if (isOverriding && overrideKind == OverrideKind.MESSAGE) restoreAudio()
        }
        playCandidate(candidates, 0, looping = false, onCompletion = finish, onAllFailed = finish)
        overrideHandler.postDelayed(finish, MESSAGE_ALERT_TIMEOUT_MS)
    }

    @Suppress("DEPRECATION")
    private fun beginAudioOverride(
        number: String,
        kind: OverrideKind,
        volumePercent: Int,
        interruptionFilter: Int
    ): Boolean {
        if (isOverriding) return false
        if (!AudioOverridePolicy.shouldOverride(
                audioManager.ringerMode,
                audioManager.getStreamVolume(AudioManager.STREAM_RING),
                interruptionFilter,
                prefs.respectDnd
            )) {
            Log.i(TAG, "No ${kind.name.lowercase()} override needed or allowed (dnd=$interruptionFilter).")
            return false
        }

        currentRingingNumber = number
        val liftDnd = notificationManager.isNotificationPolicyAccessGranted &&
            AlarmStream.blockedByDnd(notificationManager, interruptionFilter)
        savedAlarmVolume = AlarmStream.userVolume(audioManager)
        savedDndFilter = if (liftDnd) interruptionFilter else NotificationManager.INTERRUPTION_FILTER_ALL
        isOverriding = true
        overrideKind = kind
        overrideSilenced = false
        overrideGain = 1f
        prefs.savedAlarmVolume = savedAlarmVolume
        prefs.savedDndFilter = savedDndFilter
        prefs.overrideActive = true

        return try {
            Log.d(TAG, "Saved state: alarmVol=$savedAlarmVolume, dnd=$savedDndFilter")
            if (liftDnd) {
                notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                Log.d(TAG, "DND overridden to FILTER_ALL")
            } else if (notificationManager.isNotificationPolicyAccessGranted) {
                Log.d(TAG, "DND left as it is (dnd=$interruptionFilter)")
            } else {
                Log.w(TAG, "DND permission NOT granted!")
                notificationManager.notify(
                    OVERRIDE_NOTIFICATION_ID + 1,
                    NotificationCompat.Builder(this, OVERRIDE_CHANNEL_ID)
                        .setContentTitle(getString(R.string.notif_override_title))
                        .setContentText(getString(R.string.dnd_revoked_warning))
                        .setSmallIcon(R.drawable.ic_notification_sos)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setAutoCancel(true)
                        .build()
                )
            }

            if (savedAlarmVolume == OverrideStatePolicy.UNKNOWN_VOLUME) {
                savedAlarmVolume = AlarmStream.unmuteAndReadUserVolume(audioManager)
                prefs.savedAlarmVolume = savedAlarmVolume
                Log.d(TAG, "Alarm volume read once unmuted: $savedAlarmVolume")
            }

            val alarmMax = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val alarmFinal = AlertVolumePolicy.targetStreamVolume(alarmMax, volumePercent)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, alarmFinal, 0)
            Log.d(TAG, "Override playback: alarm volume=$alarmFinal (app=$volumePercent%, system=$savedAlarmVolume)")
            scheduleAlertGateCheck()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error during audio override: ${e.message}", e)
            restoreAudio()
            false
        }
    }

    fun suspendActiveAlert() {
        if (isOverriding) restoreAudio()
    }

    fun suspendMessageAlert() {
        if (isOverriding && overrideKind == OverrideKind.MESSAGE) restoreAudio()
    }

    private fun startOverrideVolumeMonitor() {
        if (overrideKind != OverrideKind.CALL) return
        val baseline = OverrideAudioSnapshot(
            ringerMode = audioManager.ringerMode,
            ringVolume = audioManager.getStreamVolume(AudioManager.STREAM_RING),
            ringMuted = audioManager.isStreamMute(AudioManager.STREAM_RING),
            alarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        )
        val monitor = object : Runnable {
            override fun run() {
                if (!isOverriding || overrideKind != OverrideKind.CALL || mediaPlayer == null) {
                    overrideVolumeMonitor = null
                    return
                }
                val current = OverrideAudioSnapshot(
                    ringerMode = audioManager.ringerMode,
                    ringVolume = audioManager.getStreamVolume(AudioManager.STREAM_RING),
                    ringMuted = audioManager.isStreamMute(AudioManager.STREAM_RING),
                    alarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                )
                when (OverrideVolumePolicy.decide(baseline, current, overrideSilenced)) {
                    OverrideVolumeAction.SILENCE -> {
                        silenceOverride()
                        refreshOverrideNotification()
                    }
                    OverrideVolumeAction.RESTORE -> {
                        restoreOverrideSound()
                        refreshOverrideNotification()
                    }
                    OverrideVolumeAction.NONE -> Unit
                }
                overrideHandler.postDelayed(this, OVERRIDE_VOLUME_POLL_MS)
            }
        }
        overrideVolumeMonitor = monitor
        overrideHandler.postDelayed(monitor, OVERRIDE_VOLUME_POLL_MS)
    }

    private fun stopOverrideVolumeMonitor() {
        overrideVolumeMonitor?.let { overrideHandler.removeCallbacks(it) }
        overrideVolumeMonitor = null
    }

    private fun toggleOverrideSilence() {
        if (!isOverriding || overrideKind != OverrideKind.CALL || mediaPlayer == null) return
        if (overrideSilenced) restoreOverrideSound() else silenceOverride()
        refreshOverrideNotification()
    }

    private fun refreshOverrideNotification() {
        if (isOverriding && overrideKind == OverrideKind.CALL) {
            notificationManager.notify(OVERRIDE_NOTIFICATION_ID, buildOverrideNotification())
        }
    }

    private fun silenceOverride() {
        if (overrideSilenced) return
        overrideSilenced = true
        try {
            mediaPlayer?.setVolume(0f, 0f)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Cannot mute override player: ${e.message}")
        }
        stopVibrationOnly()
        Log.i(TAG, "Call override silenced")
    }

    private fun restoreOverrideSound() {
        if (!overrideSilenced) return
        overrideSilenced = false
        try {
            mediaPlayer?.setVolume(overrideGain, overrideGain)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Cannot restore override player: ${e.message}")
        }
        if (!overrideForSavedContact) startVibration()
        Log.i(TAG, "Call override sound restored")
    }

    private fun scheduleAlertGateCheck() {
        overrideHandler.postDelayed(object : Runnable {
            override fun run() {
                if (!isOverriding) return
                val allowed = when (overrideKind) {
                    OverrideKind.MESSAGE -> AlertGatePolicy.allowsMessage(
                        monitoringEnabled = prefs.isServiceEnabled,
                        paused = prefs.isMuted,
                        quietHours = prefs.isInQuietPeriod(),
                        messageSoundEnabled = prefs.messageSoundEnabled
                    )
                    OverrideKind.CALL -> AlertGatePolicy.allowsCall(
                        monitoringEnabled = prefs.isServiceEnabled,
                        paused = prefs.isMuted,
                        quietHours = prefs.isInQuietPeriod()
                    )
                    null -> false
                }
                if (!allowed) {
                    Log.i(TAG, "Active alert stopped by monitoring state.")
                    restoreAudio()
                    return
                }
                overrideHandler.postDelayed(this, ALERT_GATE_CHECK_MS)
            }
        }, ALERT_GATE_CHECK_MS)
    }

    private fun buildRampCurve(ramp: CallVolumeRamp): CallVolumeRampCurve =
        CallVolumeRampPolicy.curve(
            ramp.startPercent,
            audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM),
            audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        ) { index ->
            runCatching {
                audioManager.getStreamVolumeDb(AudioManager.STREAM_ALARM, index, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
            }.getOrNull()
        }

    private fun startVolumeRamp(player: MediaPlayer, curve: CallVolumeRampCurve) {
        val startedAt = SystemClock.elapsedRealtime()
        Log.d(TAG, "Override volume ramp: initial gain=${curve.gainAt(0)}, ramps=${curve.ramps}")
        overrideHandler.post(object : Runnable {
            override fun run() {
                if (mediaPlayer !== player) return
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                val gain = curve.gainAt(elapsed)
                overrideGain = gain
                if (!overrideSilenced) {
                    try {
                        player.setVolume(gain, gain)
                    } catch (e: IllegalStateException) {
                        return
                    }
                }
                if (elapsed < CallVolumeRampPolicy.DURATION_MS) overrideHandler.postDelayed(this, CallVolumeRampPolicy.TICK_MS)
            }
        })
    }

    private fun startOverrideSound(ramp: CallVolumeRampCurve?) {
        val customUri = currentRingingNumber?.let {
            ContactRingtoneHelper.getRingtoneUri(this, it)
        }

        val useNotificationSound = prefs.overrideSoundType == PrefsManager.SOUND_TYPE_NOTIFICATION
        val defaultUri = RingtoneManager.getDefaultUri(
            if (useNotificationSound) RingtoneManager.TYPE_NOTIFICATION else RingtoneManager.TYPE_RINGTONE
        )
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

        val candidates = listOfNotNull(
            customUri?.let { it to "custom" },
            defaultUri?.let { it to "default ringtone" },
            alarmUri?.let { it to "alarm" }
        )
        playCandidate(candidates, 0, looping = prefs.overrideSoundType != PrefsManager.SOUND_TYPE_NOTIFICATION, ramp = ramp)
    }

    private fun playCandidate(
        candidates: List<Pair<Uri, String>>,
        index: Int,
        looping: Boolean,
        onCompletion: (() -> Unit)? = null,
        onAllFailed: (() -> Unit)? = null,
        ramp: CallVolumeRampCurve? = null
    ) {
        if (index >= candidates.size) {
            Log.e(TAG, "Failed to play override sound: all URIs failed")
            onAllFailed?.invoke()
            return
        }

        val (uri, label) = candidates[index]
        Log.d(TAG, "Override sound URI: $uri ($label)")

        val vol = ramp?.gainAt(0) ?: 1f
        overrideGain = vol
        val initialVolume = if (overrideSilenced) 0f else vol
        val mp = MediaPlayer()
        try {
            mp.setDataSource(this, uri)
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.isLooping = looping
            mp.setVolume(initialVolume, initialVolume)
            mp.setOnPreparedListener { player ->
                if (mediaPlayer !== player) return@setOnPreparedListener
                try {
                    player.start()
                    ramp?.let { startVolumeRamp(player, it) }
                    Log.i(TAG, "Override sound playing on ALARM stream.")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to start prepared override sound: ${e.message}")
                }
            }
            mp.setOnCompletionListener { player ->
                if (mediaPlayer === player) onCompletion?.invoke()
            }
            mp.setOnErrorListener { player, what, extra ->
                Log.e(TAG, "MediaPlayer error preparing override sound: what=$what extra=$extra")
                if (mediaPlayer === player) {
                    mediaPlayer = null
                    try { player.release() } catch (_: Exception) {}
                    Log.w(TAG, "Override sound ($label) failed asynchronously, advancing fallback chain.")
                    playCandidate(candidates, index + 1, looping, onCompletion, onAllFailed, ramp)
                } else {
                    try { player.release() } catch (_: Exception) {}
                }
                true
            }
            mp.prepareAsync()
            mediaPlayer = mp
        } catch (e: Exception) {
            Log.w(TAG, "Failed to play URI: ${e.message}")
            try { mp.release() } catch (_: Exception) {}
            playCandidate(candidates, index + 1, looping, onCompletion, onAllFailed, ramp)
        }
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        try {
            vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }

            // Pattern: wait 0ms, vibrate 500ms, pause 500ms — repeating
            val pattern = longArrayOf(0, 500, 500)
            vibrator?.vibrate(
                VibrationEffect.createWaveform(pattern, 0),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            )
            Log.i(TAG, "Vibration started.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start vibration: ${e.message}")
        }
    }

    private fun stopVibrationOnly() {
        vibrator?.cancel()
        vibrator = null
    }

    private fun stopRingtoneAndVibration() {
        mediaPlayer?.let {
            try {
                if (it.isPlaying) it.stop()
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping ringtone: ${e.message}")
            } finally {
                try {
                    it.release()
                } catch (e: Exception) {
                    Log.e(TAG, "Error releasing ringtone: ${e.message}")
                }
            }
        }
        mediaPlayer = null

        stopOverrideVolumeMonitor()
        stopVibrationOnly()
    }

    @Suppress("DEPRECATION")
    private fun restoreAudio() {
        if (!isOverriding) return

        overrideHandler.removeCallbacksAndMessages(null)

        Log.d(TAG, "Restoring state: alarmVol=$savedAlarmVolume, dnd=$savedDndFilter")

        // 1. Stop our sound and vibration
        stopRingtoneAndVibration()

        try {
            // 2. Restore the only stream modified by SOS Ring playback.
            if (AlarmStream.restore(audioManager, savedAlarmVolume)) {
                Log.d(TAG, "Alarm volume restored to $savedAlarmVolume")
            } else {
                Log.w(TAG, "Alarm volume was not readable, leaving it as it is")
            }

            // Restore DND synchronously (no ringer-mode change happens anymore)
            if (notificationManager.isNotificationPolicyAccessGranted &&
                OverrideStatePolicy.shouldRestoreDnd(savedDndFilter)
            ) {
                notificationManager.setInterruptionFilter(savedDndFilter)
                Log.d(TAG, "DND restored to $savedDndFilter")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error restoring audio state: ${e.message}", e)
        }

        isOverriding = false
        overrideKind = null
        overrideSilenced = false
        overrideForSavedContact = false
        overrideGain = 1f
        prefs.overrideActive = false
        notificationManager.cancel(OVERRIDE_NOTIFICATION_ID)
        currentRingingNumber = null
    }

    private enum class OverrideKind {
        CALL,
        MESSAGE
    }

    private fun createNotificationChannels() {
        val serviceChannel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_service_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_service_channel_desc)
        }

        val overrideChannel = NotificationChannel(
            OVERRIDE_CHANNEL_ID,
            getString(R.string.notif_override_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.notif_override_channel_desc)
        }

        notificationManager.createNotificationChannel(serviceChannel)
        notificationManager.createNotificationChannel(overrideChannel)
    }

    private fun buildPersistentNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val count = prefs.getContacts().size
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_service_title))
            .setContentText(getString(R.string.notif_service_text, count))
            .setSmallIcon(R.drawable.ic_notification_sos)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    fun refreshNotification() {
        if (!::notificationManager.isInitialized) return
        try {
            notificationManager.notify(NOTIFICATION_ID, buildPersistentNotification())
        } catch (e: SecurityException) {
            Log.e(TAG, "Cannot refresh notification: ${e.message}")
        }
    }

    private fun buildOverrideNotification(): Notification {
        val builder = NotificationCompat.Builder(this, OVERRIDE_CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_override_title))
            .setContentText(
                getString(
                    when {
                        overrideForSavedContact && overrideSilenced -> R.string.notif_override_contact_silenced
                        overrideForSavedContact -> R.string.notif_override_contact_text
                        overrideSilenced -> R.string.notif_override_silenced
                        else -> R.string.notif_override_text
                    }
                )
            )
            .setSmallIcon(R.drawable.ic_notification_sos)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)

        if (overrideKind == OverrideKind.CALL) {
            val toggleIntent = PendingIntent.getService(
                this,
                OVERRIDE_NOTIFICATION_ID,
                Intent(this, CallMonitorService::class.java).setAction(ACTION_TOGGLE_OVERRIDE_SILENCE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                0,
                getString(
                    if (overrideSilenced) R.string.notif_override_restore else R.string.notif_override_silence
                ),
                toggleIntent
            )
        }
        return builder.build()
    }
}
