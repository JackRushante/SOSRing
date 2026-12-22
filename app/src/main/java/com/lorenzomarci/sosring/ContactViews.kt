package com.lorenzomarci.sosring

import android.content.Context
import android.view.View
import android.widget.TextView
import java.util.Locale

object ContactViews {
    private const val HOUR_MS = 3_600_000L
    private const val BATTERY_WIDTH = 22.0
    private const val BATTERY_START = 2.5
    private const val BATTERY_FILL = 14.0
    private const val FULL_LEVEL = 10_000

    fun initials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val initials = when (parts.size) {
            0 -> "?"
            1 -> parts.first().take(2)
            else -> "${parts.first().first()}${parts.last().first()}"
        }
        return initials.uppercase(Locale.getDefault())
    }

    fun summaryOf(context: Context, contact: VipContact): ContactSummary = ContactSummaryPolicy.of(
        followed = Push.liveEngine()?.liveContactNumber == contact.number,
        signal = Push.contactSignal(context, contact),
        position = LastPositionStore(context).get(contact.number)
    )

    fun shortText(context: Context, contact: VipContact, summary: ContactSummary, nowMs: Long): String =
        when (summary.kind) {
            SummaryKind.POSITION -> AgeText.format(context, summary.atMs, nowMs)
            SummaryKind.SIGNAL ->
                context.getString(R.string.contact_signal_short, AgeText.format(context, summary.atMs, nowMs))
            else -> text(context, contact, summary, nowMs)
        }

    fun text(context: Context, contact: VipContact, summary: ContactSummary, nowMs: Long): String = when (summary.kind) {
        SummaryKind.FOLLOWING -> context.getString(R.string.contact_following)
        SummaryKind.SILENT -> {
            val hours = ((nowMs - summary.atMs) / HOUR_MS).toInt().coerceAtLeast(1)
            context.resources.getQuantityString(R.plurals.contact_silent, hours, hours)
        }
        SummaryKind.POSITION -> context.getString(R.string.position_age, AgeText.format(context, summary.atMs, nowMs))
        SummaryKind.SIGNAL -> context.getString(R.string.contact_signal, AgeText.format(context, summary.atMs, nowMs))
        SummaryKind.NUMBER -> contact.number
    }

    fun showBattery(view: TextView, percent: Int?, charging: Boolean) {
        view.visibility = if (percent == null) View.GONE else View.VISIBLE
        if (percent == null) return
        view.text = view.context.getString(R.string.battery_short, percent)
        view.contentDescription = BatteryText.format(view.context, percent, charging)
        val filled = (BATTERY_START + BATTERY_FILL * percent.coerceIn(0, 100) / 100.0) / BATTERY_WIDTH
        view.compoundDrawablesRelative.first()?.level = (filled * FULL_LEVEL).toInt()
    }
}
