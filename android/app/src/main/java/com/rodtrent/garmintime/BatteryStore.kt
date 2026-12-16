package com.rodtrent.garmintime

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

data class PhoneCharge(val percent: Int, val charging: Boolean)

object BatteryStore {
    private const val PREFS = "garmin_time"
    private const val WATCH_PERCENT = "watch_percent"
    private const val WATCH_CHARGING = "watch_charging"
    private const val WATCH_AT = "watch_at"
    private const val STATUS = "status"

    fun readPhone(context: Context): PhoneCharge {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return PhoneCharge(-1, false)
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val percent = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return PhoneCharge(percent, charging)
    }

    fun saveWatch(context: Context, percent: Int, charging: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(WATCH_PERCENT, percent.coerceIn(0, 100))
            .putBoolean(WATCH_CHARGING, charging)
            .putLong(WATCH_AT, System.currentTimeMillis())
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
