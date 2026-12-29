package com.lorenzomarci.sosring

import android.media.AudioManager
import android.os.SystemClock
import android.util.Log

object AlarmStream {
    private const val TAG = "AlarmStream"
    private const val UNMUTE_POLL_MS = 20L
    private const val UNMUTE_POLLS = 15

    fun userVolume(audio: AudioManager): Int = OverrideStatePolicy.volumeToSave(
        audio.getStreamVolume(AudioManager.STREAM_ALARM),
        audio.isStreamMute(AudioManager.STREAM_ALARM),
        audio.getStreamMinVolume(AudioManager.STREAM_ALARM)
    )

    fun unmuteAndReadUserVolume(audio: AudioManager): Int {
        try {
            audio.adjustStreamVolume(AudioManager.STREAM_ALARM, AudioManager.ADJUST_UNMUTE, 0)
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot unmute the alarm stream: ${e.message}")
        }
        var volume = userVolume(audio)
        var polls = 0
        while (volume == OverrideStatePolicy.UNKNOWN_VOLUME && polls < UNMUTE_POLLS) {
            SystemClock.sleep(UNMUTE_POLL_MS)
            volume = userVolume(audio)
            polls++
        }
        return volume
    }

    fun restore(audio: AudioManager, savedVolume: Int): Boolean {
        val minVolume = audio.getStreamMinVolume(AudioManager.STREAM_ALARM)
        if (!OverrideStatePolicy.shouldRestoreVolume(savedVolume, minVolume)) return false
        audio.setStreamVolume(AudioManager.STREAM_ALARM, savedVolume, 0)
        return true
    }
}
