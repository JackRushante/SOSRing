package com.lorenzomarci.sosring

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build

enum class ExitCause {
    SYSTEM_MEMORY,
    CRASH,
    NOT_RESPONDING,
    STOPPED_BY_USER,
    STOPPED_BY_SYSTEM,
    UPDATED,
    OTHER
}

data class AppExit(val timestamp: Long, val cause: ExitCause)

object AppExitLog {

    fun causeOf(reason: Int): ExitCause = when (reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> ExitCause.SYSTEM_MEMORY
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> ExitCause.CRASH
        ApplicationExitInfo.REASON_ANR -> ExitCause.NOT_RESPONDING
        ApplicationExitInfo.REASON_USER_REQUESTED,
        ApplicationExitInfo.REASON_USER_STOPPED -> ExitCause.STOPPED_BY_USER
        ApplicationExitInfo.REASON_SIGNALED,
        ApplicationExitInfo.REASON_PERMISSION_CHANGE,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
        ApplicationExitInfo.REASON_DEPENDENCY_DIED,
        ApplicationExitInfo.REASON_FREEZER,
        ApplicationExitInfo.REASON_OTHER -> ExitCause.STOPPED_BY_SYSTEM
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE,
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> ExitCause.UPDATED
        else -> ExitCause.OTHER
    }

    fun recent(context: Context, limit: Int): List<AppExit> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val manager = context.getSystemService(ActivityManager::class.java)
        return manager.getHistoricalProcessExitReasons(context.packageName, 0, limit)
            .map { AppExit(it.timestamp, causeOf(it.reason)) }
    }
}
