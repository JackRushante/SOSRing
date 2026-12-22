package com.lorenzomarci.sosring

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.widget.Toast
import androidx.core.net.toUri
import com.google.android.material.button.MaterialButton
import com.lorenzomarci.sosring.databinding.ActivityLiveMapBinding

class LiveMapActivity : BaseActivity() {

    private lateinit var binding: ActivityLiveMapBinding
    private lateinit var database: SosRingDatabase
    private lateinit var prefs: PrefsManager
    private lateinit var lastPositions: LastPositionStore
    private var trackMap: TrackMap? = null
    private var intervalButtons: List<Pair<MaterialButton, Int>> = emptyList()
    private var sessionId = ""
    private var number = ""
    private var contactName = ""
    private var isLive = false
    private var mapReady = false
    private var hadPoints = false
    private var sessionEnded = false
    private var endReason: String? = null
    private var followEnabled = true
    private var hasCentered = false
    private var lastCenteredPointId: Long? = null
    private var shownPoints: List<LocationPoint> = emptyList()

    private val isPositionMode: Boolean get() = sessionId.isBlank()
    private val refreshHandler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            refresh()
            if (!sessionEnded) refreshHandler.postDelayed(this, if (isPositionMode) POSITION_REFRESH_MS else REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLiveMapBinding.inflate(layoutInflater)
        setContentView(binding.root)

        database = SosRingDatabase.getInstance(this)
        prefs = PrefsManager(this)
        lastPositions = LastPositionStore(this)
        sessionId = intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
        number = intent.getStringExtra(EXTRA_NUMBER).orEmpty()
        isLive = intent.getBooleanExtra(EXTRA_IS_LIVE, false)
        contactName = intent.getStringExtra(EXTRA_CONTACT_NAME).orEmpty()
            .ifBlank { getString(R.string.live_map_title) }

        if (sessionId.isBlank() && number.isBlank()) {
            Toast.makeText(this, getString(R.string.live_track_no_session), Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        endReason = savedInstanceState?.getString(STATE_END_REASON)

        binding.tvContactName.text = contactName
        setupMap(savedInstanceState)
        setupControls()
        showOnlyHere()
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_REQUEST, false)) requestPosition()
    }

    private fun setupMap(savedInstanceState: Bundle?) {
        val map = TrackMapProvider.create(this)
        trackMap = map
        binding.mapContainer.addView(
            map.view,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        binding.tvAttribution.visibility = View.GONE
        map.onAttributionChanged { text ->
            binding.tvAttribution.text = text
            binding.tvAttribution.visibility = visibleIf(text.isNotEmpty())
        }
        binding.btnMapStyle.visibility = visibleIf(map.styles.size > 1)
        map.onUserMoved { setFollowEnabled(false) }
        map.onCreate(savedInstanceState?.getBundle(STATE_MAP)) {
            map.setStyle(prefs.mapStyle)
            mapReady = true
            refresh()
            if (sessionEnded) show(shownPoints)
        }
        val onLayout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            map.setInsets(binding.topPanel.bottom, binding.root.height - binding.bottomPanel.top)
        }
        binding.topPanel.addOnLayoutChangeListener(onLayout)
        binding.bottomPanel.addOnLayoutChangeListener(onLayout)
    }

    private fun setupControls() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnRecenter.setOnClickListener {
            setFollowEnabled(true)
            centerOnLatest(shownPoints, force = true)
        }
        binding.btnOpenMaps.setOnClickListener { openInMaps() }
        binding.btnMapStyle.setOnClickListener { showStyleMenu(it) }
        binding.btnRefreshPosition.setOnClickListener { if (isPositionMode) requestPosition() else reopenPosition() }
        binding.btnFollow.setOnClickListener { follow() }
        binding.btnStopFollow.setOnClickListener { Push.liveEngine()?.stopLiveTracking(); refresh() }
        intervalButtons = listOf(binding.btnIntervalFast, binding.btnIntervalNormal, binding.btnIntervalLight)
            .zip(Push.liveEngine()?.liveIntervalOptions ?: LiveIntervalPolicy.OPTIONS)
        intervalButtons.forEach { (button, seconds) -> button.text = getString(intervalLabel(button.id), seconds) }
        binding.intervalGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            val seconds = intervalButtons.firstOrNull { it.first.id == checkedId }?.second
            if (isChecked && seconds != null) Push.liveEngine()?.updateLiveInterval(seconds)
        }
        binding.positionActions.visibility = visibleIf(isPositionMode)
    }

    private fun intervalLabel(buttonId: Int): Int = when (buttonId) {
        R.id.btnIntervalFast -> R.string.live_interval_fast
        R.id.btnIntervalLight -> R.string.live_interval_light
        else -> R.string.live_interval_normal
    }

    override fun onStart() {
        super.onStart()
        trackMap?.onStart()
    }

    override fun onResume() {
        super.onResume()
        trackMap?.onResume()
        showOnlyHere()
        refreshHandler.post(refreshRunnable)
    }

    private fun showOnlyHere() {
        PositionRequests.visibleNumber = number
        PositionRequests.visibleSession = sessionId.ifBlank { null }
    }

    override fun onPause() {
        refreshHandler.removeCallbacks(refreshRunnable)
        PositionRequests.visibleNumber = null
        PositionRequests.visibleSession = null
        trackMap?.onPause()
        super.onPause()
    }

    override fun onStop() {
        trackMap?.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        trackMap?.onDestroy()
        super.onDestroy()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        trackMap?.onLowMemory()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_END_REASON, endReason)
        trackMap?.let { map -> outState.putBundle(STATE_MAP, Bundle().also(map::onSaveInstanceState)) }
    }

    private fun refresh() {
        if (isPositionMode) refreshPosition() else refreshSession()
    }

    private fun refreshPosition() {
        val now = System.currentTimeMillis()
        val request = PositionRequests.current(number, now)
        val position = lastPositions.get(number)
        val problem = when (request.phase) {
            PositionRequestPhase.FAILED -> request.message
            PositionRequestPhase.NO_ANSWER -> getString(R.string.location_no_response, contactName)
            else -> null
        }
        val age = position?.let { getString(R.string.position_age, AgeText.format(this, it.fixAtMs, now)) }
        val waiting = request.phase == PositionRequestPhase.WAITING
        val status = problem ?: when {
            waiting && age != null -> getString(R.string.position_age_updating, age)
            waiting -> getString(R.string.position_waiting)
            else -> age ?: getString(R.string.position_none)
        }
        showStatus(status, multiline = problem != null || waiting)
        val accuracy = position?.takeIf { it.accuracy > 0f }
            ?.let { getString(R.string.position_accuracy, it.accuracy.toInt()) }
        showStats(listOfNotNull(age.takeIf { problem != null }, accuracy, batteryText(position)).joinToString(" · "))
        binding.btnRefreshPosition.isEnabled = canAsk(now)
        show(listOfNotNull(position?.toPoint(number)))
    }

    private fun batteryText(position: KnownPosition?): String? =
        position?.battery?.let { BatteryText.format(this, it, position.charging) }

    private fun canAsk(nowMs: Long): Boolean {
        val request = PositionRequests.current(number, nowMs)
        val interval = RequestRatePolicy.askIntervalMs(lastPositions.get(number)?.version ?: 1)
        return request.phase == PositionRequestPhase.IDLE || nowMs - request.sinceMs >= interval
    }

    private fun refreshSession() {
        if (sessionEnded) return
        val now = System.currentTimeMillis()
        val engine = Push.liveEngine()
        engine?.heartbeat(now)
        if (isLive && engine?.getLiveSessionId() != sessionId) {
            endSession(now)
            return
        }
        val points = database.getPointsForSession(sessionId)
        if (points.isEmpty() && hadPoints) {
            endSession(now)
            return
        }
        if (points.isNotEmpty()) hadPoints = true
        val intervalMs = (engine?.liveIntervalSeconds ?: LiveIntervalPolicy.DEFAULT) * 1000L
        val state = LiveMapStateFactory.fromPoints(points, isLive, now, intervalMs = intervalMs)
        val problem = if (state.status in PROBLEM_STATES) engine?.liveProblem() else null
        val battery = if (state.status == LiveMapStatus.LIVE) batteryText(lastPositions.get(number)) else null
        showStatus(
            problem ?: listOfNotNull(resolveStatusText(state), battery).joinToString(" · "),
            multiline = problem != null
        )
        renderStats(points, includeRecent = state.status == LiveMapStatus.LIVE)
        renderLiveActions(engine)
        show(points)
    }

    private fun renderLiveActions(engine: PushEngine?) {
        binding.liveActions.visibility = visibleIf(isLive)
        val canChange = engine?.canChangeLiveInterval == true
        binding.intervalGroup.visibility = visibleIf(canChange)
        if (!canChange) return
        val checked = intervalButtons.firstOrNull { it.second == engine?.liveIntervalSeconds }?.first?.id ?: return
        if (binding.intervalGroup.checkedButtonId != checked) binding.intervalGroup.check(checked)
    }

    private fun endSession(nowMs: Long) {
        sessionEnded = true
        val wasLive = isLive
        isLive = false
        val points = database.getPointsForSession(sessionId)
        val state = LiveMapStateFactory.fromPoints(points, isLive = false, nowMs = nowMs, sessionEnded = true)
        if (wasLive && endReason == null) endReason = Push.liveEngine()?.liveEndReason()
        showStatus(endReason ?: resolveStatusText(state), multiline = endReason != null)
        renderStats(points, includeRecent = false)
        binding.liveActions.visibility = View.GONE
        binding.positionActions.visibility = visibleIf(wasLive && contact() != null)
        val lastKnown = points.ifEmpty { shownPoints }.ifEmpty { listOfNotNull(lastPositions.get(number)?.toPoint(number)) }
        show(lastKnown)
        refreshHandler.removeCallbacks(refreshRunnable)
    }

    private fun show(points: List<LocationPoint>) {
        shownPoints = points
        binding.btnOpenMaps.visibility = visibleIf(points.isNotEmpty())
        if (!mapReady) return
        trackMap?.render(points)
        centerOnLatest(points, force = false)
    }

    private fun showStatus(text: String, multiline: Boolean) {
        binding.tvStatus.maxLines = if (multiline) PROBLEM_MAX_LINES else 1
        binding.tvStatus.text = text
    }

    private fun showStats(text: String) {
        binding.tvStats.text = text
        binding.tvStats.visibility = visibleIf(text.isNotEmpty())
    }

    private fun renderStats(points: List<LocationPoint>, includeRecent: Boolean) {
        val stats = LiveTrackStatsPolicy.compute(points, includeRecent)
        if (stats == null) {
            showStats("")
            return
        }
        val duration = formatDuration(stats.durationMs)
        val distance = formatDistance(stats.distanceMeters)
        val average = formatSpeed(stats.averageKmh)
        val recent = if (includeRecent) measuredSpeed(points.last()) ?: stats.recentKmh else null
        showStats(
            if (recent != null) {
                getString(R.string.live_map_stats_recent, duration, distance, average, formatSpeed(recent))
            } else {
                getString(R.string.live_map_stats, duration, distance, average)
            }
        )
    }

    private fun measuredSpeed(latest: LocationPoint): Double? =
        lastPositions.get(latest.contactNumber)?.takeIf { it.fixAtMs == latest.timestamp }?.speedKmh?.toDouble()

    private fun formatDuration(durationMs: Long): String {
        val totalMinutes = ((durationMs + 30_000L) / 60_000L).coerceAtLeast(1L)
        return if (totalMinutes < 60L) {
            getString(R.string.live_map_duration_min, totalMinutes.toInt())
        } else {
            getString(R.string.live_map_duration_h, (totalMinutes / 60L).toInt(), (totalMinutes % 60L).toInt())
        }
    }

    private fun formatDistance(meters: Double): String {
        return if (meters < 1_000.0) {
            getString(R.string.live_map_distance_m, meters.toInt())
        } else {
            getString(R.string.live_map_distance_km, meters / 1_000.0)
        }
    }

    private fun formatSpeed(kmh: Double): String = getString(R.string.live_map_speed, kmh)

    private fun setFollowEnabled(enabled: Boolean) {
        if (followEnabled == enabled) return
        followEnabled = enabled
        binding.btnRecenter.setBackgroundResource(
            if (enabled) R.drawable.bg_badge_soft else R.drawable.live_map_panel_bg
        )
    }

    private fun centerOnLatest(points: List<LocationPoint>, force: Boolean) {
        val latest = points.lastOrNull() ?: return
        if (!mapReady || (!force && (!followEnabled || latest.id == lastCenteredPointId))) return
        lastCenteredPointId = latest.id
        trackMap?.centerOn(latest.lat, latest.lon, firstFix = !hasCentered)
        hasCentered = true
    }

    private fun requestPosition() {
        val contact = contact() ?: return
        if (!canAsk(System.currentTimeMillis())) return
        val block = Push.locationBlock(this, contact)
        if (block != null || !Push.requestLocation(this, contact)) {
            PositionRequests.notSent(number, block ?: getString(R.string.location_service_not_running))
        }
        setFollowEnabled(true)
        refresh()
    }

    private fun reopenPosition() {
        startActivity(positionIntent(this, number, contactName, requestNow = true))
        finish()
    }

    private fun follow() {
        val contact = contact() ?: return
        val engine = Push.liveEngine()
        if (engine?.liveContactNumber == number) {
            openLiveMap(engine)
            return
        }
        if (engine == null) {
            val block = Push.locationBlock(this, contact) ?: getString(R.string.location_service_not_running)
            Toast.makeText(this, block, Toast.LENGTH_LONG).show()
            return
        }
        LiveFollowDialog.show(this, contact) {
            openLiveMap(engine)
        }
    }

    private fun openLiveMap(engine: PushEngine) {
        val session = engine.getLiveSessionId() ?: return
        startActivity(intent(this, session, contactName, true, number))
        finish()
    }

    private fun contact(): VipContact? = prefs.getContacts().find { it.number == number }

    private fun showStyleMenu(anchor: View) {
        val map = trackMap ?: return
        val menu = PopupMenu(this, anchor)
        map.styles.forEach { style ->
            menu.menu.add(MENU_GROUP, style.ordinal, style.ordinal, styleName(style)).isChecked = style == prefs.mapStyle
        }
        menu.menu.setGroupCheckable(MENU_GROUP, true, true)
        menu.setOnMenuItemClickListener { item ->
            val style = MapStyle.entries[item.itemId]
            prefs.mapStyle = style
            map.setStyle(style)
            true
        }
        menu.show()
    }

    private fun styleName(style: MapStyle): String = getString(
        when (style) {
            MapStyle.SATELLITE -> R.string.map_style_satellite
            MapStyle.ROADS -> R.string.map_style_roads
            MapStyle.TERRAIN -> R.string.map_style_terrain
        }
    )

    private fun openInMaps() {
        val uri = LiveMapUriFactory.latestPointUri(shownPoints, contactName)
        if (uri.isEmpty()) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri.toUri()))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, getString(R.string.live_map_no_maps_app), Toast.LENGTH_SHORT).show()
        }
    }

    private fun visibleIf(condition: Boolean): Int = if (condition) View.VISIBLE else View.GONE

    private fun KnownPosition.toPoint(contactNumber: String) =
        LocationPoint(fixAtMs, contactNumber, "", lat, lon, accuracy, fixAtMs)

    private fun resolveStatusText(state: LiveMapState): String {
        return when (state.status) {
            LiveMapStatus.WAITING_FIRST -> getString(R.string.live_map_status_waiting)
            LiveMapStatus.NO_POINTS -> getString(R.string.live_map_status_no_points)
            LiveMapStatus.ENDED -> getString(R.string.live_map_status_ended)
            LiveMapStatus.STALLED -> getString(R.string.live_map_status_stalled, state.ageSeconds)
            LiveMapStatus.LIVE -> {
                if (state.ageSeconds <= 5) {
                    getString(R.string.live_map_status_live_now)
                } else {
                    getString(R.string.live_map_status_live_ago, state.ageSeconds)
                }
            }
            LiveMapStatus.HISTORY -> {
                if (state.pointCount == 1) {
                    getString(R.string.live_map_status_history_one)
                } else {
                    getString(R.string.live_map_status_history_many, state.pointCount)
                }
            }
        }
    }

    companion object {
        private const val PROBLEM_MAX_LINES = 8
        private const val EXTRA_SESSION_ID = "session_id"
        private const val EXTRA_CONTACT_NAME = "contact_name"
        private const val EXTRA_IS_LIVE = "is_live"
        private const val EXTRA_NUMBER = "number"
        private const val EXTRA_REQUEST = "request"
        private const val STATE_MAP = "map"
        private const val STATE_END_REASON = "end_reason"
        private const val MENU_GROUP = 1
        private const val REFRESH_MS = 2_000L
        private const val POSITION_REFRESH_MS = 1_000L
        private val PROBLEM_STATES = setOf(LiveMapStatus.WAITING_FIRST, LiveMapStatus.STALLED)

        fun intent(
            context: Context,
            sessionId: String,
            contactName: String,
            isLive: Boolean,
            number: String
        ): Intent {
            return Intent(context, LiveMapActivity::class.java).apply {
                putExtra(EXTRA_SESSION_ID, sessionId)
                putExtra(EXTRA_CONTACT_NAME, contactName)
                putExtra(EXTRA_IS_LIVE, isLive)
                putExtra(EXTRA_NUMBER, number)
            }
        }

        fun positionPendingIntent(context: Context, contact: VipContact): PendingIntent {
            val intent = positionIntent(context, contact.number, contact.name).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context, contact.number.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun positionIntent(
            context: Context,
            number: String,
            contactName: String,
            requestNow: Boolean = false
        ): Intent {
            return Intent(context, LiveMapActivity::class.java).apply {
                putExtra(EXTRA_NUMBER, number)
                putExtra(EXTRA_CONTACT_NAME, contactName)
                putExtra(EXTRA_REQUEST, requestNow)
            }
        }
    }
}
