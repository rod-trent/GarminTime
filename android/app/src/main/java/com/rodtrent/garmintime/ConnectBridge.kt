package com.rodtrent.garmintime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import com.garmin.android.connectiq.ConnectIQ
import com.garmin.android.connectiq.IQApp
import com.garmin.android.connectiq.IQDevice
import com.garmin.android.connectiq.exception.InvalidStateException
import com.garmin.android.connectiq.exception.ServiceUnavailableException

/**
 * Talks to Garmin Connect Mobile. Phone battery goes to both Connect IQ apps.
 * Watch battery comes back from the watch app and is stored for the widget.
 */
class ConnectBridge(private val app: Context) {
    private val connectIQ: ConnectIQ = ConnectIQ.getInstance(app, ConnectIQ.IQConnectType.WIRELESS)
    private val watchApp = IQApp(AppIds.WATCH_APP)
    private val fieldApp = IQApp(AppIds.DATA_FIELD)
    private val handler = Handler(Looper.getMainLooper())
    private val apps = listOf(watchApp, fieldApp)

    private var sdkReady = false
    private var started = false
    private var devices: List<IQDevice> = emptyList()
    private var lastPayload: String? = null

    private val tick = object : Runnable {
        override fun run() {
            sendPhoneBattery(force = true)
            handler.postDelayed(this, KEEPALIVE_MS)
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            sendPhoneBattery(force = false)
            WatchBatteryWidget.update(context)
        }
    }

    private val sdkListener = object : ConnectIQ.ConnectIQListener {
        override fun onSdkReady() {
            sdkReady = true
            BatteryStore.setStatus(app, "Connected to Garmin Connect")
            refreshDevices()
            sendPhoneBattery(force = true)
        }

        override fun onInitializeError(status: ConnectIQ.IQSdkErrorStatus) {
            sdkReady = false
            BatteryStore.setStatus(app, errorText(status))
        }

        override fun onSdkShutDown() {
            sdkReady = false
            BatteryStore.setStatus(app, "Garmin Connect disconnected")
        }
    }

    private val messageListener = ConnectIQ.IQApplicationEventListener { _, _, message, status ->
        if (status != ConnectIQ.IQMessageStatus.SUCCESS) {
            return@IQApplicationEventListener
        }
        val text = messageText(message) ?: return@IQApplicationEventListener
        if (!text.startsWith("w:")) {
            return@IQApplicationEventListener
        }
        val parts = text.split(":")
        val percent = parts.getOrNull(1)?.toIntOrNull() ?: return@IQApplicationEventListener
        val charging = parts.getOrNull(2) == "1"
        BatteryStore.saveWatch(app, percent, charging)
        WatchBatteryWidget.update(app)
    }

    fun start() {
        if (started) {
            if (sdkReady) {
                refreshDevices()
                sendPhoneBattery(force = true)
            }
            return
        }
        started = true
        app.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        connectIQ.initialize(app, false, sdkListener)
        handler.postDelayed(tick, KEEPALIVE_MS)
    }

    fun sendPhoneBattery(force: Boolean) {
        if (!sdkReady) {
            return
        }
        val phone = BatteryStore.readPhone(app)
        if (phone.percent < 0) {
            return
        }
        val payload = "p:${phone.percent}:${if (phone.charging) 1 else 0}"
        if (!force && payload == lastPayload) {
            return
        }
        lastPayload = payload
        var sent = 0
        for (device in devices) {
            val connected = try {
                connectIQ.getDeviceStatus(device) == IQDevice.IQDeviceStatus.CONNECTED
            } catch (_: InvalidStateException) {
                false
            } catch (_: ServiceUnavailableException) {
                false
            }
            if (!connected) {
                continue
            }
            for (iqApp in apps) {
                try {
                    connectIQ.sendMessage(device, iqApp, payload) { _, _, _ -> }
                    sent += 1
                } catch (_: InvalidStateException) {
                } catch (_: ServiceUnavailableException) {
                }
            }
        }
        if (sent == 0 && devices.isEmpty()) {
            BatteryStore.setStatus(app, "No Garmin device paired in Garmin Connect")
        }
    }

    private fun refreshDevices() {
        devices = try {
            connectIQ.knownDevices ?: emptyList()
        } catch (_: InvalidStateException) {
            emptyList()
        } catch (_: ServiceUnavailableException) {
            emptyList()
        }
        for (device in devices) {
            for (iqApp in apps) {
                try {
                    connectIQ.registerForAppEvents(device, iqApp, messageListener)
                } catch (_: InvalidStateException) {
                } catch (_: ServiceUnavailableException) {
                }
            }
        }
        val connected = devices.count { device ->
            try {
                connectIQ.getDeviceStatus(device) == IQDevice.IQDeviceStatus.CONNECTED
            } catch (_: Exception) {
                false
            }
        }
        if (devices.isEmpty()) {
            BatteryStore.setStatus(app, "No Garmin device paired in Garmin Connect")
        } else if (connected == 0) {
            BatteryStore.setStatus(app, "Paired, waiting for the watch")
        } else {
            BatteryStore.setStatus(app, "Watch connected")
        }
    }

    private fun messageText(message: List<*>?): String? {
        val first = message?.firstOrNull() ?: return null
        return when (first) {
            is String -> first
            else -> message.joinToString(separator = "") { it?.toString().orEmpty() }
        }
    }

    private fun errorText(status: ConnectIQ.IQSdkErrorStatus): String {
        return when (status) {
            ConnectIQ.IQSdkErrorStatus.GCM_NOT_INSTALLED -> "Install Garmin Connect, then open this app again"
            ConnectIQ.IQSdkErrorStatus.GCM_UPGRADE_NEEDED -> "Update Garmin Connect, then open this app again"
            ConnectIQ.IQSdkErrorStatus.SERVICE_ERROR -> "Garmin Connect is unavailable"
            else -> "Could not connect to Garmin Connect"
        }
    }

    companion object {
        private const val KEEPALIVE_MS = 15 * 60 * 1000L
    }
}
