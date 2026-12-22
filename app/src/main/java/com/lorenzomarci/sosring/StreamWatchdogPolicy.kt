package com.lorenzomarci.sosring

object StreamWatchdogPolicy {
    /** ntfy manda un keepalive ogni 45 s: 3 minuti di silenzio = stream morto. */
    const val STALE_AFTER_MS = 3 * 60 * 1000L

    /** Intervallo del watchdog: setAndAllowWhileIdle in Doze scatta comunque a finestre. */
    const val CHECK_INTERVAL_MS = 15 * 60 * 1000L

    fun isStale(lastActivityMs: Long, nowMs: Long): Boolean =
        nowMs - lastActivityMs > STALE_AFTER_MS
}
