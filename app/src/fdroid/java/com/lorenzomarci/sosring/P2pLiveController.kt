package com.lorenzomarci.sosring

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import java.util.UUID

object P2pLiveController {

    private const val TAG = "P2pLiveController"
    private const val CHANNEL_ID = "sosring_push"
    private const val LIVE_NOTIFICATION_ID = 8
    private const val OUTGOING_NOTIFICATION_ID = 9
    private const val STALL_NOTIFICATION_ID = 10
    val INTERVAL_OPTIONS =
        listOf(P2pMessageFactory.MIN_LIVE_INTERVAL_SEC, LiveIntervalPolicy.DEFAULT, LiveIntervalPolicy.LIGHT)

    private val outHandler = Handler(Looper.getMainLooper())
    private val inHandler = Handler(Looper.getMainLooper())

    private var outSessionId: String? = null
    private var outPeerNumber: String? = null
    private var outPeerName: String? = null
    private var outStartedAtMs: Long = 0L
    private var outFirstPointReceived = false

    // Deadline su orologio a muro: i postDelayed (uptime) si fermano in deep
    // sleep, la fine sessione deve restare verificabile in ogni momento.
    private var outDeadlineMs = 0L
    private var lastPointAtMs = 0L
    private var outStaleNotified = false
    private var outProblem: String? = null
    private var outLastFixMs: Long? = null
    private var outPeerVersion = 1

    @Volatile var outgoingIntervalSec = LiveIntervalPolicy.DEFAULT
        private set

    @Volatile var outgoingEndReason: String? = null
        private set

    private var inSessionId: String? = null
    private var inRequesterNumber: String? = null
    private var inStartedAtMs: Long = 0L
    private var inDeadlineMs = 0L
    private var inIntervalMs = LiveIntervalPolicy.DEFAULT * 1000L
    private var lastFixAtMs = 0L
    private var inStaleNotified = false
    private var inFirstFixSent = false
    private var inNoFixReported = false
    private var inDeliveryWarned = false
    private var inRequesterName: String? = null
    private var inCallback: LocationHelper.LiveCallback? = null
    private var locationHelper: LocationHelper? = null

    val outgoingContactNumber: String? get() = outPeerNumber
    fun outgoingSessionId(): String? = outSessionId
    fun hasActiveIncomingSession(): Boolean = inSessionId != null
    fun outgoingProblem(): String? = if (outSessionId != null) outProblem else null
    val canChangeOutgoingInterval: Boolean
        get() = outSessionId != null && outPeerVersion >= PositionPayload.VERSION

    fun startOutgoing(context: Context, contact: VipContact, durationMinutes: Int): Boolean {
        if (outSessionId != null) return false
        val peer = PeerStore(context).get(contact.number) ?: return false
        val sessionId = UUID.randomUUID().toString()
        outSessionId = sessionId
        outPeerNumber = contact.number
        outPeerName = contact.name
        outStartedAtMs = System.currentTimeMillis()
        outFirstPointReceived = false
        outDeadlineMs = LiveSessionPolicy.deadlineMs(outStartedAtMs, durationMinutes)
        lastPointAtMs = 0L
        outStaleNotified = false
        outProblem = null
        outLastFixMs = null
        outPeerVersion = LastPositionStore(context).get(contact.number)?.version ?: 1
        outgoingIntervalSec = LiveIntervalPolicy.DEFAULT
        outgoingEndReason = null
        P2pSendClock.mark(contact.number, outStartedAtMs)
        val appContext = context.applicationContext
        P2pMessaging.sendTo(
            peer,
            P2pMessageFactory.liveStart(sessionId, durationMinutes, outgoingIntervalSec),
            attempts = ControlRetryPolicy.MAX_ATTEMPTS,
            ttlSeconds = WebPushSender.CONTROL_TTL_SECONDS,
            onFailure = { failure ->
                outHandler.post {
                    reportOutgoingProblem(
                        appContext, sessionId, P2pMessaging.deliveryFailureText(appContext, failure, contact.name)
                    )
                }
            }
        )
        outHandler.postDelayed({ stopOutgoing(context, sendEnd = true) }, durationMinutes * 60_000L)
        scheduleOutgoingWatchdog(appContext)
        outHandler.postDelayed({
            if (outSessionId == sessionId && outProblem == null &&
                LiveNoResponsePolicy.timedOut(outStartedAtMs, outFirstPointReceived, System.currentTimeMillis())
            ) {
                reportOutgoingProblem(appContext, sessionId, appContext.getString(R.string.p2p_no_answer, contact.name))
            }
        }, LiveNoResponsePolicy.NO_RESPONSE_MS)
        notify(
            context,
            context.getString(R.string.location_live_started, contact.name, durationMinutes),
            liveMapIntent(context, sessionId, contact.name),
            ongoing = false,
            notificationId = OUTGOING_NOTIFICATION_ID
        )
        Log.i(TAG, "outgoing live started session=$sessionId to ${contact.number}")
        return true
    }

    fun changeOutgoingInterval(context: Context, seconds: Int): Boolean {
        val sessionId = outSessionId ?: return false
        val peer = outPeerNumber?.let { PeerStore(context).get(it) } ?: return false
        if (!canChangeOutgoingInterval || seconds !in INTERVAL_OPTIONS) return false
        if (seconds == outgoingIntervalSec) return true
        outgoingIntervalSec = seconds
        sendControl(peer, P2pMessageFactory.liveUpdate(sessionId, seconds))
        return true
    }

    fun onIntervalRequested(context: Context, senderNumber: String, sessionId: String, seconds: Int) {
        val appContext = context.applicationContext
        inHandler.post {
            val callback = inCallback
            val fromRequester = PhoneUtils.matches(senderNumber, inRequesterNumber ?: "")
            val remainingMs = inDeadlineMs - System.currentTimeMillis()
            if (callback == null || inSessionId != sessionId || !fromRequester || remainingMs <= 0) return@post
            if (seconds * 1000L == inIntervalMs) return@post
            inIntervalMs = seconds * 1000L
            locationHelper?.stopLiveTracking()
            locationHelper?.startLiveTracking(callback, intervalMillis = inIntervalMs, maxDurationMillis = remainingMs)
            Log.i(TAG, "live interval changed to ${seconds}s")
        }
    }

    fun stopOutgoing(context: Context, sendEnd: Boolean) {
        val sessionId = outSessionId ?: return
        val peerNumber = outPeerNumber
        outHandler.removeCallbacksAndMessages(null)
        if (sendEnd && peerNumber != null) {
            PeerStore(context).get(peerNumber)?.let { sendControl(it, P2pMessageFactory.liveStop(sessionId)) }
        }
        SosRingDatabase.getInstance(context).clearSession(sessionId)
        outSessionId = null
        outPeerNumber = null
        outPeerName = null
        outFirstPointReceived = false
        outDeadlineMs = 0L
        lastPointAtMs = 0L
        outStaleNotified = false
        outProblem = null
        LocalBroadcastManager.getInstance(context).sendBroadcast(Intent(Push.ACTION_CONTACTS_UPDATED))
        NotificationManagerCompat.from(context).cancel(OUTGOING_NOTIFICATION_ID)
        Log.i(TAG, "outgoing live stopped session=$sessionId")
    }

    fun onPointReceived(context: Context, senderNumber: String, sessionId: String, position: KnownPosition) {
        if (outSessionId != sessionId) {
            Log.w(TAG, "live point for inactive session, ignoring")
            return
        }
        val peerNumber = outPeerNumber
        if (peerNumber == null || !PhoneUtils.matches(senderNumber, peerNumber)) {
            Log.w(TAG, "live point for session=$sessionId from unexpected sender, ignoring")
            return
        }
        outPeerVersion = position.version
        if (FixOrderPolicy.isNewer(outLastFixMs, position.fixAtMs)) {
            outLastFixMs = position.fixAtMs
            LastPositionStore(context).save(peerNumber, position)
            SosRingDatabase.getInstance(context).insertPoint(
                peerNumber, sessionId, position.lat, position.lon, position.accuracy, position.fixAtMs
            )
        }
        outFirstPointReceived = true
        lastPointAtMs = System.currentTimeMillis()
        outStaleNotified = false
        outProblem = null
        LocalBroadcastManager.getInstance(context).sendBroadcast(Intent(Push.ACTION_CONTACTS_UPDATED))
    }

    /** The asked phone refused or cannot serve the live session: say why on the map and in a notification. */
    fun onErrorReceived(context: Context, senderNumber: String, sessionId: String, text: String) {
        val peerNumber = outPeerNumber
        if (outSessionId != sessionId || peerNumber == null || !PhoneUtils.matches(senderNumber, peerNumber)) {
            Log.w(TAG, "live error for inactive session or from unexpected sender, ignoring")
            return
        }
        outHandler.post { reportOutgoingProblem(context.applicationContext, sessionId, text) }
    }

    private fun reportOutgoingProblem(appContext: Context, sessionId: String, text: String) {
        if (outSessionId != sessionId) return
        outProblem = text
        if (PositionRequests.visibleSession != sessionId) {
            notify(appContext, text, liveMapIntent(appContext, sessionId, outPeerName ?: ""), ongoing = false, notificationId = OUTGOING_NOTIFICATION_ID)
        }
        LocalBroadcastManager.getInstance(appContext).sendBroadcast(Intent(Push.ACTION_CONTACTS_UPDATED))
        Log.w(TAG, "outgoing live session=$sessionId problem reported")
    }

    fun onEndReceived(context: Context, senderNumber: String, sessionId: String, byPerson: Boolean) {
        if (outSessionId == sessionId) {
            val peerNumber = outPeerNumber
            if (peerNumber != null && PhoneUtils.matches(senderNumber, peerNumber)) {
                val reason = if (byPerson) context.getString(R.string.live_stopped_by_person, outPeerName ?: "?") else null
                outgoingEndReason = reason
                val onScreen = PositionRequests.visibleSession == sessionId
                stopOutgoing(context, sendEnd = false)
                if (reason != null && !onScreen) {
                    notify(context, reason, openAppIntent(context), ongoing = false, notificationId = OUTGOING_NOTIFICATION_ID)
                }
            } else {
                Log.w(TAG, "live end for session=$sessionId from unexpected sender, ignoring")
            }
        }
        if (inSessionId == sessionId) {
            val requesterNumber = inRequesterNumber
            if (requesterNumber != null && PhoneUtils.matches(senderNumber, requesterNumber)) {
                stopIncoming(context, sendEnd = false)
            } else {
                Log.w(TAG, "live end for session=$sessionId from unexpected sender, ignoring")
            }
        }
    }

    /**
     * Starts sharing to [requester]; returns why it cannot, or null when it started (or the
     * same session is already running). A new session from the same peer replaces the old one:
     * its end message may have been lost, and ignoring the new start left the requester waiting.
     */
    fun startIncoming(
        context: Context,
        requester: Peer,
        requesterName: String,
        sessionId: String,
        durationMinutes: Int,
        intervalSeconds: Int
    ): LocationUnavailableReason? {
        if (inSessionId == sessionId) {
            Log.w(TAG, "live start for session=$sessionId already active, ignoring duplicate")
            return null
        }
        val replacing = inSessionId != null && PhoneUtils.matches(inRequesterNumber ?: "", requester.number)
        if (replacing) {
            Log.i(TAG, "live start from ${requester.number} replaces its previous session")
            stopIncoming(context, sendEnd = false)
        }
        val requestedMs = durationMinutes * 60_000L
        val usedMsToday = LiveConsentUsageStore(context).usedMsToday(requester.number)
        if (!LiveConsentBudget.allow(usedMsToday, requestedMs, LiveConsentBudget.DAILY_CAP_MS)) {
            Log.w(TAG, "live start from ${requester.number} rejected, daily budget exceeded")
            return LocationUnavailableReason.LIVE_LIMIT
        }
        stopIncoming(context, sendEnd = false)
        inSessionId = sessionId
        inRequesterNumber = requester.number
        inRequesterName = requesterName
        inStartedAtMs = System.currentTimeMillis()
        inDeadlineMs = LiveSessionPolicy.deadlineMs(inStartedAtMs, durationMinutes)
        inIntervalMs = intervalSeconds * 1000L
        lastFixAtMs = inStartedAtMs
        inStaleNotified = false
        inFirstFixSent = false
        inNoFixReported = false
        inDeliveryWarned = false
        CallMonitorService.getInstance()?.setLocationForegroundType(true)
        val helper = LocationHelper(context)
        locationHelper = helper
        val appContext = context.applicationContext
        val callback = object : LocationHelper.LiveCallback {
            override fun onLocationUpdate(location: Location) {
                val active = inSessionId ?: return
                val now = System.currentTimeMillis()
                if (LiveSessionPolicy.isExpired(inDeadlineMs, now)) {
                    stopIncoming(appContext, sendEnd = true)
                    return
                }
                lastFixAtMs = now
                inStaleNotified = false
                inFirstFixSent = true
                val contact = PrefsManager(appContext).getContacts()
                    .firstOrNull { PhoneUtils.matches(requester.number, it.number) }
                if (contact == null || !contact.locationEnabled) {
                    Log.w(TAG, "consent revoked mid-session for ${requester.number}, stopping")
                    stopIncoming(appContext, sendEnd = true)
                    return
                }
                P2pMessaging.sendTo(
                    requester,
                    P2pMessageFactory.livePoint(active, location.toKnownPosition()),
                    onFailure = { failure -> inHandler.post { onLivePointUndelivered(appContext, active, failure) } }
                )
            }

            override fun onLiveError(message: String) {
                Log.e(TAG, "incoming live error: $message")
            }
        }
        inCallback = callback
        helper.startLiveTracking(
            callback,
            intervalMillis = inIntervalMs,
            maxDurationMillis = durationMinutes * 60_000L,
            sendLastKnown = true
        )
        inHandler.removeCallbacksAndMessages(null)
        inHandler.postDelayed({ stopIncoming(context, sendEnd = true) }, durationMinutes * 60_000L)
        inHandler.postDelayed({ incomingWatchdogTick(appContext) }, LiveSessionPolicy.WATCHDOG_TICK_MS)
        notify(context, context.getString(R.string.location_live_started, requesterName, durationMinutes), openAppIntent(context), ongoing = true, withStop = true, notificationId = LIVE_NOTIFICATION_ID)
        Log.i(TAG, "incoming live started session=$sessionId from ${requester.number}")
        return null
    }

    /** Positions do not reach the requester: tell the owner once; a stale pairing ends the session. */
    private fun onLivePointUndelivered(appContext: Context, sessionId: String, failure: PushFailure) {
        if (inSessionId != sessionId) return
        val name = inRequesterName ?: inRequesterNumber ?: "?"
        if (!inDeliveryWarned) {
            inDeliveryWarned = true
            notify(appContext, P2pMessaging.answerFailureText(appContext, failure, name), openAppIntent(appContext), ongoing = false, notificationId = STALL_NOTIFICATION_ID)
        }
        if (failure == PushFailure.STALE_PAIRING) {
            Log.w(TAG, "live points to a stale endpoint, stopping session=$sessionId")
            stopIncoming(appContext, sendEnd = false)
        }
    }

    fun stopIncomingIfRequester(context: Context, number: String) {
        if (P2pRevocationPolicy.matchesActiveRequester(inRequesterNumber, number)) {
            stopIncoming(context, sendEnd = true)
        }
    }

    fun stopIncoming(context: Context, sendEnd: Boolean, byPerson: Boolean = false) {
        val sessionId = inSessionId ?: return
        val requesterNumber = inRequesterNumber
        val startedAtMs = inStartedAtMs
        locationHelper?.stopLiveTracking()
        locationHelper = null
        CallMonitorService.getInstance()?.setLocationForegroundType(false)
        inHandler.removeCallbacksAndMessages(null)
        if (sendEnd && requesterNumber != null) {
            PeerStore(context).get(requesterNumber)?.let { sendControl(it, P2pMessageFactory.liveStop(sessionId, byPerson)) }
        }
        if (requesterNumber != null) {
            LiveConsentUsageStore(context).addUsage(requesterNumber, System.currentTimeMillis() - startedAtMs, startedAtMs)
        }
        inSessionId = null
        inRequesterNumber = null
        inStartedAtMs = 0L
        inDeadlineMs = 0L
        lastFixAtMs = 0L
        inStaleNotified = false
        inFirstFixSent = false
        inNoFixReported = false
        inDeliveryWarned = false
        inRequesterName = null
        inCallback = null
        NotificationManagerCompat.from(context).cancel(LIVE_NOTIFICATION_ID)
        Log.i(TAG, "incoming live stopped session=$sessionId")
    }

    /**
     * No fix since the start (indoors, GPS cold start, no network location): tell the requester
     * once, so the map shows the cause instead of waiting. The session keeps trying.
     */
    private fun reportNoFirstFixIfLate(appContext: Context, nowMs: Long) {
        if (inFirstFixSent || inNoFixReported) return
        if (!LiveNoResponsePolicy.firstFixLate(inStartedAtMs, nowMs)) return
        val sessionId = inSessionId ?: return
        val requesterNumber = inRequesterNumber ?: return
        val requester = PeerStore(appContext).get(requesterNumber) ?: return
        inNoFixReported = true
        val reason = P2pMessaging.failedFixReason(appContext, CallMonitorService.getInstance() != null)
        Log.w(TAG, "no first fix for live session=$sessionId: ${reason.code}")
        // Not a location-log failure: the session keeps trying and may still deliver positions.
        P2pMessaging.replyUnavailable(
            appContext, requester, inRequesterName ?: requesterNumber, reason, sessionId, logFailure = false
        )
    }

    private fun sendControl(peer: Peer, payload: ByteArray) {
        P2pMessaging.sendTo(
            peer,
            payload,
            attempts = ControlRetryPolicy.MAX_ATTEMPTS,
            ttlSeconds = WebPushSender.CONTROL_TTL_SECONDS
        )
    }

    /**
     * Enforcement su orologio a muro, chiamato dai poll della UI: chiude le
     * sessioni la cui deadline è passata mentre i timer uptime dormivano.
     */
    fun heartbeat(context: Context, nowMs: Long) {
        if (outSessionId != null && LiveSessionPolicy.isExpired(outDeadlineMs, nowMs)) {
            stopOutgoing(context, sendEnd = true)
        }
        if (inSessionId != null && LiveSessionPolicy.isExpired(inDeadlineMs, nowMs)) {
            stopIncoming(context, sendEnd = true)
        }
    }

    private fun scheduleOutgoingWatchdog(appContext: Context) {
        outHandler.postDelayed({ outgoingWatchdogTick(appContext) }, LiveSessionPolicy.WATCHDOG_TICK_MS)
    }

    private fun outgoingWatchdogTick(appContext: Context) {
        if (outSessionId == null) return
        val now = System.currentTimeMillis()
        if (LiveSessionPolicy.isExpired(outDeadlineMs, now)) {
            stopOutgoing(appContext, sendEnd = true)
            return
        }
        if (!outStaleNotified && outFirstPointReceived && PositionRequests.visibleSession != outSessionId &&
            LiveSessionPolicy.isStale(lastPointAtMs, outgoingIntervalSec * 1000L, now)
        ) {
            outStaleNotified = true
            val staleSec = (now - lastPointAtMs) / 1000
            notify(
                appContext,
                appContext.getString(R.string.live_updates_stalled, outPeerName ?: "?", staleSec),
                null,
                ongoing = false,
                notificationId = STALL_NOTIFICATION_ID
            )
        }
        scheduleOutgoingWatchdog(appContext)
    }

    private fun incomingWatchdogTick(appContext: Context) {
        if (inSessionId == null) return
        val now = System.currentTimeMillis()
        if (LiveSessionPolicy.isExpired(inDeadlineMs, now)) {
            stopIncoming(appContext, sendEnd = true)
            return
        }
        reportNoFirstFixIfLate(appContext, now)
        if (LiveSessionPolicy.isStale(lastFixAtMs, inIntervalMs, now)) {
            restartIncomingUpdates(appContext, now)
        }
        inHandler.postDelayed({ incomingWatchdogTick(appContext) }, LiveSessionPolicy.WATCHDOG_TICK_MS)
    }

    // Fail-safe: il provider può smettere di consegnare fix in silenzio (budget
    // maxUpdates esaurito, provider disabilitato): riavvia la richiesta per il
    // tempo residuo invece di lasciare morire la sessione.
    private fun restartIncomingUpdates(appContext: Context, nowMs: Long) {
        val callback = inCallback ?: return
        val remainingMs = inDeadlineMs - nowMs
        if (remainingMs <= 0) return
        Log.w(TAG, "No GPS fix for ${(nowMs - lastFixAtMs) / 1000}s during live session, restarting updates")
        if (!inStaleNotified) {
            inStaleNotified = true
            notify(appContext, appContext.getString(R.string.live_send_stalled), openAppIntent(appContext), ongoing = false, notificationId = STALL_NOTIFICATION_ID)
        }
        locationHelper?.stopLiveTracking()
        locationHelper?.startLiveTracking(callback, intervalMillis = inIntervalMs, maxDurationMillis = remainingMs)
        lastFixAtMs = nowMs
    }

    private fun notify(context: Context, text: String, contentIntent: PendingIntent?, ongoing: Boolean, withStop: Boolean = false, notificationId: Int = LIVE_NOTIFICATION_ID) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.notif_location_channel_name), NotificationManager.IMPORTANCE_HIGH)
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("SOS Ring")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
        if (contentIntent != null) builder.setContentIntent(contentIntent)
        if (withStop) {
            val stopIntent = Intent(context, P2pLiveStopReceiver::class.java).apply { action = P2pLiveStopReceiver.ACTION_STOP }
            val stopPending = PendingIntent.getBroadcast(context, 0, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(0, context.getString(R.string.location_live_stop), stopPending)
        }
        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (e: SecurityException) {
            Log.e(TAG, "notify failed: ${e.message}")
        }
    }

    private fun liveMapIntent(context: Context, sessionId: String, contactName: String): PendingIntent {
        val intent = LiveMapActivity.intent(context, sessionId, contactName, true, outPeerNumber.orEmpty()).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(context, sessionId.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP }
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
