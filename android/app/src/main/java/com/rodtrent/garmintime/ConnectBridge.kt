package com.rodtrent.garmintime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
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
    private var deliveredPayload: String? = null
    private var lastSendAt = 0L
    private var lastHeardId = Long.MIN_VALUE
    private var lastRecoverAt = 0L

    private val tick = object : Runnable {
        override fun run() {
            if (sdkReady) {
                refreshDevices()
            }
            val stale = watchReadingStale()
            sendPhoneBattery(force = stale || deliveredPayload == null)
            if (!sdkReady) {
                reconnect()
            }
            val delay = when {
                stale -> STALE_RETRY_MS
                deliveredPayload == null -> RETRY_MS
                else -> KEEPALIVE_MS
            }
            handler.postDelayed(this, delay)
        }
    }

    private val deviceListener = ConnectIQ.IQDeviceEventListener { _, status ->
        if (status == IQDevice.IQDeviceStatus.CONNECTED) {
            refreshDevices()
            sendPhoneBattery(force = true)
        } else {
            refreshDevices()
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            sendPhoneBattery(force = false)
            WatchBatteryWidget.update(context)
        }
    }

    private val sdkListener: ConnectIQ.ConnectIQListener = object : ConnectIQ.ConnectIQListener {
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
            if (!started) {
                BatteryStore.setStatus(app, "Garmin Connect disconnected")
                return
            }
            BatteryStore.setStatus(app, "Reconnecting to Garmin Connect")
            handler.postDelayed({ reconnect() }, RETRY_MS)
        }
    }

    private val messageListener = ConnectIQ.IQApplicationEventListener { device, _, message, status ->
        if (status != ConnectIQ.IQMessageStatus.SUCCESS || device == null) {
            return@IQApplicationEventListener
        }
        noteHeard(device)
        val text = messageText(message)?.trim() ?: return@IQApplicationEventListener
        if (!text.startsWith("w:")) {
            return@IQApplicationEventListener
        }
        val parts = text.split(":")
        val percent = parts.getOrNull(1)?.toIntOrNull() ?: return@IQApplicationEventListener
        val charging = parts.getOrNull(2) == "1"
        BatteryStore.saveWatch(app, percent, charging)
        BatteryStore.setStatus(app, "Watch connected")
        WatchBatteryWidget.update(app)
        // The watch only learns the phone battery from our reply.
        sendPhoneBattery(force = false)
    }

    fun start() {
        if (started) {
            if (sdkReady) {
                refreshDevices()
                sendPhoneBattery(force = true)
            } else {
                reconnect()
            }
            return
        }
        started = true
        try {
            ContextCompat.registerReceiver(
                app,
                batteryReceiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            connectIQ.initialize(app, false, sdkListener)
        } catch (_: Exception) {
            sdkReady = false
            BatteryStore.setStatus(app, "Could not connect to Garmin Connect")
        }
        handler.postDelayed(tick, RETRY_MS)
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
        val now = System.currentTimeMillis()
        if (!force && payload == deliveredPayload && now - lastSendAt < QUIET_MS) {
            return
        }
        if (!force && payload != deliveredPayload && now - lastSendAt < RETRY_MS) {
            return
        }
        val stale = watchReadingStale()
        val targets = devices.filter { device ->
            deviceConnected(device) || device.deviceIdentifier == lastHeardId || (stale && devices.size == 1)
        }
        if (targets.isEmpty()) {
            if (devices.isEmpty()) {
                BatteryStore.setStatus(app, "No Garmin device paired in Garmin Connect")
            }
            return
        }
        lastSendAt = now
        for (device in targets) {
            saveWatchName(device)
            for (iqApp in apps) {
                try {
                    connectIQ.sendMessage(device, iqApp, payload) { _, _, status ->
                        if (status == ConnectIQ.IQMessageStatus.SUCCESS) {
                            deliveredPayload = payload
                        } else if (deliveredPayload != payload) {
                            BatteryStore.setStatus(app, "Phone battery was not delivered")
                        }
                    }
                } catch (_: InvalidStateException) {
                } catch (_: ServiceUnavailableException) {
                }
            }
        }
    }

    private fun noteHeard(device: IQDevice) {
        lastHeardId = device.deviceIdentifier
        if (devices.none { it.deviceIdentifier == device.deviceIdentifier }) {
            devices = devices + device
        }
        saveWatchName(device)
    }

    private fun saveWatchName(device: IQDevice) {
        val name = device.friendlyName?.trim().orEmpty()
        if (name.isNotEmpty() && name != BatteryStore.watchName(app)) {
            BatteryStore.saveWatchName(app, name)
            WatchBatteryWidget.update(app)
        }
    }

    private fun deviceConnected(device: IQDevice): Boolean {
        return try {
            connectIQ.getDeviceStatus(device) == IQDevice.IQDeviceStatus.CONNECTED
        } catch (_: InvalidStateException) {
            false
        } catch (_: ServiceUnavailableException) {
            false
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
            try {
                connectIQ.registerForDeviceEvents(device, deviceListener)
            } catch (_: InvalidStateException) {
            } catch (_: ServiceUnavailableException) {
            }
            for (iqApp in apps) {
                try {
                    connectIQ.registerForAppEvents(device, iqApp, messageListener)
                } catch (_: InvalidStateException) {
                } catch (_: ServiceUnavailableException) {
                }
            }
        }
        val connected = devices.count { device -> deviceConnected(device) }
        val named = devices.firstOrNull { deviceConnected(it) } ?: devices.firstOrNull()
        if (named != null) {
            saveWatchName(named)
        }
        if (devices.isEmpty()) {
            BatteryStore.setStatus(app, "No Garmin device paired in Garmin Connect")
        } else if (connected == 0) {
            BatteryStore.setStatus(app, "Paired, waiting for the watch")
        } else if (watchReadingStale()) {
            BatteryStore.setStatus(app, "Watch connected, waiting for a new reading")
        } else {
            BatteryStore.setStatus(app, "Watch connected")
        }
    }

    private fun watchReadingStale(): Boolean {
        val updatedAt = BatteryStore.watchUpdatedAt(app)
        if (updatedAt == 0L) {
            return true
        }
        return System.currentTimeMillis() - updatedAt > STALE_MS
    }

    private fun reconnect() {
        val now = System.currentTimeMillis()
        if (sdkReady || now - lastRecoverAt < RETRY_MS) {
            return
        }
        lastRecoverAt = now
        BatteryStore.setStatus(app, "Reconnecting to Garmin Connect")
        try {
            connectIQ.initialize(app, false, sdkListener)
        } catch (_: Exception) {
            BatteryStore.setStatus(app, "Could not connect to Garmin Connect")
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
        private const val RETRY_MS = 5 * 1000L
        private const val STALE_RETRY_MS = 30 * 1000L
        private const val STALE_MS = 20 * 60 * 1000L
        private const val QUIET_MS = 4 * 1000L
    }
}
