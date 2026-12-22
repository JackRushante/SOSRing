package com.lorenzomarci.sosring

import android.content.Context

object AgeText {
    fun format(context: Context, atMs: Long, nowMs: Long): String {
        val age = PositionTextPolicy.age(atMs, nowMs)
        return when (age.unit) {
            AgeUnit.NOW -> context.getString(R.string.age_now)
            AgeUnit.SECONDS -> context.getString(R.string.age_seconds, age.value)
            AgeUnit.MINUTES -> context.getString(R.string.age_minutes, age.value)
            AgeUnit.HOURS -> context.getString(R.string.age_hours, age.value)
            AgeUnit.DAYS -> context.getString(R.string.age_days, age.value)
        }
    }
}

object BatteryText {
    fun format(context: Context, percent: Int, charging: Boolean): String =
        context.getString(if (charging) R.string.battery_charging else R.string.battery_level, percent)
}
