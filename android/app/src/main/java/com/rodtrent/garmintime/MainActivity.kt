package com.rodtrent.garmintime

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1000L)
        }
    }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        startSync()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS).also {
                // The permission callback starts sync. Refresh the widget now either way.
                WatchBatteryWidget.update(this)
            }
        } else {
            startSync()
        }
    }

    private fun startSync() {
        try {
            SyncService.start(this)
        } catch (_: Exception) {
            BatteryStore.setStatus(this, "Could not start watch sync")
        }
        WatchBatteryWidget.update(this)
    }

    override fun onStart() {
        super.onStart()
        startSync()
        handler.post(refresh)
    }

    override fun onStop() {
        handler.removeCallbacks(refresh)
        super.onStop()
    }

    private fun render() {
        val watch = BatteryStore.watchPercent(this)
        val watchCharging = BatteryStore.watchCharging(this)
        val watchName = BatteryStore.watchName(this).trim()
        findViewById<TextView>(R.id.watch_label).text = watchName.ifEmpty { getString(R.string.watch_label) }
        findViewById<TextView>(R.id.watch_value).text = formatPercent(watch, watchCharging)
        val updatedAt = BatteryStore.watchUpdatedAt(this)
        findViewById<TextView>(R.id.watch_updated).text = if (updatedAt == 0L) {
            "Waiting for the watch"
        } else {
            "Updated " + DateUtils.getRelativeTimeSpanString(updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        }

        val phone = BatteryStore.readPhone(this)
        findViewById<TextView>(R.id.phone_value).text = formatPercent(phone.percent, phone.charging)
        findViewById<TextView>(R.id.status).text = BatteryStore.status(this)
    }

    private fun formatPercent(percent: Int, charging: Boolean): String {
        if (percent < 0) {
            return "--%"
        }
        return if (charging) "$percent%+" else "$percent%"
    }
}
