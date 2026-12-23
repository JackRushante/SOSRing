package com.lorenzomarci.sosring

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.provider.ContactsContract.PhoneLookup
import android.util.Log

object SavedContacts {
    private const val TAG = "SavedContacts"

    fun nameToRing(
        context: Context,
        prefs: PrefsManager,
        number: String,
        interruptionFilter: Int = context.getSystemService(NotificationManager::class.java).currentInterruptionFilter
    ): String? {
        val shouldRing = SavedContactRingPolicy.shouldRing(
            enabled = prefs.ringSavedContacts,
            callsAllowed = AlertGatePolicy.allowsCall(prefs.isServiceEnabled, prefs.isMuted, prefs.isInQuietPeriod()),
            ringerMode = context.getSystemService(AudioManager::class.java).ringerMode,
            interruptionFilter = interruptionFilter
        )
        return if (shouldRing) findName(context, number) else null
    }

    private fun findName(context: Context, number: String): String? {
        if (number.isBlank()) return null
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return try {
            context.contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) ?: number else null
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "READ_CONTACTS permission missing: ${e.message}")
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Contact lookup refused: ${e.message}")
            null
        }
    }
}
