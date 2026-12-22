package com.lorenzomarci.sosring

import android.content.Context

object ContactBook {
    fun save(context: Context, contacts: List<VipContact>) {
        PrefsManager(context).saveContacts(contacts)
        LastPositionStore(context).keepOnly(contacts.map { it.number })
        CallMonitorService.getInstance()?.refreshNotification()
    }
}
