package com.rodtrent.garmintime

import android.content.Context
import android.os.BatteryManager

data class PhoneCharge(val percent: Int, val charging: Boolean)

object BatteryStore {
    private const val PREFS = "garmin_time"
    private const val WATCH_PERCENT = "watch_percent"
    private const val WATCH_CHARGING = "watch_charging"
    private const val WATCH_AT = "watch_at"
    private const val WATCH_NAME = "watch_name"
    private const val STATUS = "status"

    fun readPhone(context: Context): PhoneCharge {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val percent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return PhoneCharge(if (percent in 0..100) percent else -1, manager.isCharging)
    }

    fun saveWatch(context: Context, percent: Int, charging: Boolean, at: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(WATCH_PERCENT, percent.coerceIn(0, 100))
            .putBoolean(WATCH_CHARGING, charging)
            .putLong(WATCH_AT, at)
            .apply()
    }

    fun watchPercent(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (prefs.contains(WATCH_PERCENT)) prefs.getInt(WATCH_PERCENT, -1) else -1
    }

    fun watchCharging(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(WATCH_CHARGING, false)
    }

    fun watchUpdatedAt(context: Context): Long {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(WATCH_AT, 0L)
    }

    fun saveWatchName(context: Context, name: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(WATCH_NAME, name)
            .apply()
    }

    fun watchName(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(WATCH_NAME, "")
            .orEmpty()
    }

    fun setStatus(context: Context, status: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(STATUS, status)
            .apply()
    }

    fun status(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(STATUS, "Starting") ?: "Starting"
    }
}
