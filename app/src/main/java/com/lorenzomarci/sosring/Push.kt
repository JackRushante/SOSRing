package com.lorenzomarci.sosring

import android.app.Activity
import android.content.Context

object Push {
    const val ACTION_CONTACTS_UPDATED = "com.lorenzomarci.sosring.CONTACTS_UPDATED"

    val supportsLiveTracking: Boolean get() = PushProvider.supportsLiveTracking
    val supportsServerConfig: Boolean get() = PushProvider.supportsServerConfig

    val supportsContactStatus: Boolean get() = PushProvider.supportsContactStatus

    fun canStart(context: Context): Boolean = PushProvider.canStart(context)
    fun start(context: Context) = PushProvider.start(context)
    fun engine(): PushEngine? = PushProvider.engine()

    fun restart(context: Context) {
        val running = engine()
        if (running == null && CallMonitorService.getInstance() == null) return
        running?.stop()
        if (canStart(context)) start(context)
        PushWatchdog.schedule(context)
    }

    fun liveEngine(): PushEngine? = PushProvider.liveEngine()
    fun verifySetup(context: Context): PushSetupStatus = PushProvider.verifySetup(context)
    fun locationBlock(context: Context, contact: VipContact): String? = PushProvider.locationBlock(context, contact)

    fun requestWait(context: Context, contact: VipContact, follow: Boolean): String? =
        PushProvider.requestWait(context, contact, follow)

    fun contactSignal(context: Context, contact: VipContact): ContactSignal? = PushProvider.contactSignal(context, contact)
    fun isWatched(context: Context, contact: VipContact): Boolean = PushProvider.isWatched(context, contact)

    fun setWatched(context: Context, contact: VipContact, watched: Boolean) =
        PushProvider.setWatched(context, contact, watched)

    fun ensureRegistered(activity: Activity) = PushProvider.ensureRegistered(activity)

    fun requestLocation(context: Context, contact: VipContact): Boolean =
        PushProvider.requestLocation(context, contact)

    fun canRequestLocation(context: Context, number: String): Boolean =
        PushProvider.canRequestLocation(context, number)

    fun startLiveTracking(context: Context, contact: VipContact, minutes: Int): Boolean =
        PushProvider.startLiveTracking(context, contact, minutes)

    fun onLocationSharingRevoked(context: Context, number: String) =
        PushProvider.onLocationSharingRevoked(context, number)
}
