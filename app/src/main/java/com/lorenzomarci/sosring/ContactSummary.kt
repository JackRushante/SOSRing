package com.lorenzomarci.sosring

data class ContactSignal(
    val seenAtMs: Long,
    val battery: Int?,
    val charging: Boolean,
    val batteryAtMs: Long,
    val silent: Boolean,
    val lastExit: String?
)

enum class SummaryKind { FOLLOWING, SILENT, POSITION, SIGNAL, NUMBER }

data class ContactSummary(
    val kind: SummaryKind,
    val atMs: Long = 0L,
    val battery: Int? = null,
    val charging: Boolean = false
)

object ContactSummaryPolicy {
    fun of(followed: Boolean, signal: ContactSignal?, position: KnownPosition?): ContactSummary {
        val fromSignal = signal?.battery != null && signal.batteryAtMs >= (position?.fixAtMs ?: 0L)
        val battery = if (fromSignal) signal?.battery else position?.battery ?: signal?.battery
        val charging = if (fromSignal || position?.battery == null) signal?.charging == true else position.charging
        return when {
            followed -> ContactSummary(SummaryKind.FOLLOWING, battery = battery, charging = charging)
            signal?.silent == true -> ContactSummary(SummaryKind.SILENT, signal.seenAtMs)
            position != null -> ContactSummary(SummaryKind.POSITION, position.fixAtMs, battery, charging)
            signal != null -> ContactSummary(SummaryKind.SIGNAL, signal.seenAtMs, battery, charging)
            else -> ContactSummary(SummaryKind.NUMBER)
        }
    }
}
