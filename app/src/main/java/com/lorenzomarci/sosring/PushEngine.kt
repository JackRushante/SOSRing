package com.lorenzomarci.sosring

interface PushEngine {
    val liveContactNumber: String?
    val isConnected: Boolean get() = true
    fun requestLocation(contact: VipContact)
    fun runDiscovery()
    fun startLiveTracking(contact: VipContact, durationMinutes: Int = 15): Boolean
    fun stopLiveTracking()
    fun getLiveSessionId(): String?

    val liveIntervalOptions: List<Int> get() = LiveIntervalPolicy.OPTIONS
    val liveIntervalSeconds: Int get() = LiveIntervalPolicy.DEFAULT
    val canChangeLiveInterval: Boolean get() = false
    fun updateLiveInterval(seconds: Int): Boolean = false

    /** Why the outgoing live session gets no positions, when known; shown on the live map. */
    fun liveProblem(): String? = null
    fun liveEndReason(): String? = null

    /**
     * Enforcement opportunistico dello stato live su orologio a muro: i timer
     * uptime-based possono scattare in ritardo dopo il deep sleep, quindi ogni
     * poll della UI o evento di rete deve poter chiudere le sessioni scadute.
     */
    fun heartbeat(nowMs: Long) {}

    /**
     * Chiamato da [PushWatchdog] su orologio a muro: se lo stream push tace da
     * troppo (riconnessione persa o timer fermo in deep sleep) lo riapre.
     */
    fun checkStream(nowMs: Long) {}

    fun resubscribe()
    fun broadcastKeyRotated()
    fun stop()
}
