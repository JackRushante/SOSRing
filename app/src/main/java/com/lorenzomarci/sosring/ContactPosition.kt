package com.lorenzomarci.sosring

import android.content.Context
import android.widget.Toast

object ContactPosition {

    fun open(context: Context, contact: VipContact) {
        if (openFollowed(context, contact)) return
        val block = Push.locationBlock(context, contact)
        val alreadyAsked =
            PositionRequests.current(contact.number, System.currentTimeMillis()).phase != PositionRequestPhase.IDLE
        if (block != null && !alreadyAsked) {
            Toast.makeText(context, block, Toast.LENGTH_LONG).show()
            return
        }
        val canAsk = block == null && Push.requestWait(context, contact, follow = false) == null
        context.startActivity(LiveMapActivity.positionIntent(context, contact.number, contact.name, requestNow = canAsk))
    }

    fun openFollowed(context: Context, contact: VipContact): Boolean {
        val engine = Push.liveEngine() ?: return false
        val session = engine.getLiveSessionId() ?: return false
        if (engine.liveContactNumber != contact.number) return false
        context.startActivity(LiveMapActivity.intent(context, session, contact.name, true, contact.number))
        return true
    }

    fun follow(context: Context, contact: VipContact, onStarted: () -> Unit) {
        if (Push.liveEngine() == null && Push.supportsServerConfig) {
            val problem = Push.locationBlock(context, contact) ?: context.getString(R.string.location_service_not_running)
            Toast.makeText(context, problem, Toast.LENGTH_LONG).show()
            return
        }
        LiveFollowDialog.show(context, contact, onStarted)
    }
}
