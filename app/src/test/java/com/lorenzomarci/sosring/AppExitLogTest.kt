package com.lorenzomarci.sosring

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class AppExitLogTest {
    private fun check(cause: ExitCause, vararg reasons: Int) =
        reasons.forEach { assertEquals("reason $it", cause, AppExitLog.causeOf(it)) }

    @Test fun systemClosures() {
        check(ExitCause.SYSTEM_MEMORY, ApplicationExitInfo.REASON_LOW_MEMORY)
        check(
            ExitCause.STOPPED_BY_SYSTEM,
            ApplicationExitInfo.REASON_SIGNALED,
            ApplicationExitInfo.REASON_PERMISSION_CHANGE,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
            ApplicationExitInfo.REASON_DEPENDENCY_DIED,
            ApplicationExitInfo.REASON_FREEZER,
            ApplicationExitInfo.REASON_OTHER
        )
    }

    @Test fun appFaults() {
        check(
            ExitCause.CRASH,
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE
        )
        check(ExitCause.NOT_RESPONDING, ApplicationExitInfo.REASON_ANR)
    }

    @Test fun userClosuresAndUpdates() {
        check(ExitCause.STOPPED_BY_USER, ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED)
        check(ExitCause.UPDATED, ApplicationExitInfo.REASON_PACKAGE_UPDATED, ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE)
    }

    @Test fun unknownReasons() =
        check(ExitCause.OTHER, ApplicationExitInfo.REASON_UNKNOWN, ApplicationExitInfo.REASON_EXIT_SELF, 999)
}
