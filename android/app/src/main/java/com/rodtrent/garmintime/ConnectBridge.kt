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
 *
 * Only one message is in flight at a time. [pump] decides what goes next.
 */
class ConnectBridge(
    private val app: Context,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val connectIQ: ConnectIQ = ConnectIQ.getInstance(app, ConnectIQ.IQConnectType.WIRELESS)
    private val watchApp = IQApp(AppIds.WATCH_APP)
    private val fieldApp = IQApp(AppIds.DATA_FIELD)
    private val handler = Handler(Looper.getMainLooper())
    private val apps = listOf(watchApp, fieldApp)

    private class Delivery {
        var delivered: String? = null
        var deliveredAt = 0L
        var attemptedAt = 0L
        var failures = 0
        var requested = false
        val tried = mutableSetOf<Long>()

        fun retryAt(): Long = attemptedAt + SyncPolicy.backoff(failures)
    }

    private class InFlight(
        val device: IQDevice,
        val iqApp: IQApp,
        val payload: String,
        val connected: Boolean
    )

    private val watch = Delivery()
    private val field = Delivery()

    private var sdkReady = false
    private var started = false
    private var resetting = false
    private var initError: String? = null
    private var devices: List<IQDevice> = emptyList()
    private var connectedIds: Set<Long> = emptySet()
    private var lastHeardId = Long.MIN_VALUE
    private var lastHeardAt = 0L
    private var lastRecoverAt = 0L
    private var lastResetAt = 0L
    private var inFlight: InFlight? = null
    private var quietUntil = 0L
    private var fieldHoldUntil = 0L
    private var unanswered = 0
    private var unansweredAt = 0L
    private var refreshing = false

    private val pumpLater = Runnable { pump() }

    private val sendTimeout = Runnable {
        val sent = inFlight ?: return@Runnable
        onSendFinished(sent, delivered = false)
    }

    private val reconnectLater = Runnable { reconnect() }

    private val tick = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, SyncPolicy.CHECK_MS)
        }
    }

    private val deviceListener = ConnectIQ.IQDeviceEventListener { device, status ->
        val sent = inFlight
        if (sent != null && status != IQDevice.IQDeviceStatus.CONNECTED &&
            sent.device.deviceIdentifier == device?.deviceIdentifier
        ) {
            // The SDK drops pending send callbacks when the device disconnects.
            clearInFlight()
        }
        if (!refreshing) {
            refreshDevices()
            pump()
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            WatchBatteryWidget.update(context)
            // Handler delays pause while the phone sleeps, so check here too.
            check()
        }
    }

    private val sdkListener: ConnectIQ.ConnectIQListener = object : ConnectIQ.ConnectIQListener {
        override fun onSdkReady() {
            sdkReady = true
            resetting = false
            initError = null
            handler.removeCallbacks(reconnectLater)
            watch.requested = true
            refreshDevices()
            pump()
        }

        override fun onInitializeError(status: ConnectIQ.IQSdkErrorStatus) {
            sdkReady = false
            resetting = false
            initError = errorText(status)
            updateStatus()
        }

        override fun onSdkShutDown() {
            sdkReady = false
            clearInFlight()
            if (resetting) {
                return
            }
            // Garmin Connect stopped. Whatever stalled it is gone with it.
            clearStall()
            connectedIds = emptySet()
            updateStatus()
            handler.removeCallbacks(reconnectLater)
            handler.postDelayed(reconnectLater, RETRY_MS)
        }
    }

    private val messageListener = ConnectIQ.IQApplicationEventListener { device, _, message, status ->
        if (status != ConnectIQ.IQMessageStatus.SUCCESS || device == null) {
            return@IQApplicationEventListener
        }
        val text = messageText(message)?.trim() ?: return@IQApplicationEventListener
        if (!text.startsWith("w:")) {
            return@IQApplicationEventListener
        }
        val parts = text.split(":")
        val percent = parts.getOrNull(1)?.toIntOrNull() ?: return@IQApplicationEventListener
        val charging = parts.getOrNull(2) == "1"
        val now = clock()
        noteHeard(device, now)
        BatteryStore.saveWatch(app, percent, charging, now)
        unanswered = 0
        watch.failures = 0
        val sent = inFlight
        if (sent != null && sent.iqApp === watchApp) {
            // The watch answered before Garmin Connect confirmed the send.
            onSendFinished(sent, delivered = true)
            unanswered = 0
        }
        fieldHoldUntil = 0L
        quietUntil = maxOf(quietUntil, now + SyncPolicy.GAP_MS)
        updateStatus()
        WatchBatteryWidget.update(app)
        pump()
    }

    fun start() {
        if (started) {
            if (sdkReady) {
                refreshDevices()
                val now = clock()
                if (now - watch.attemptedAt >= SyncPolicy.MANUAL_GAP_MS) {
                    watch.requested = true
                }
                pump()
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
        } catch (_: Exception) {
        }
        lastRecoverAt = clock()
        initializeSdk()
        handler.postDelayed(tick, SyncPolicy.CHECK_MS)
    }

    private fun check() {
        if (!sdkReady) {
            reconnect()
            return
        }
        refreshDevices()
        pump()
    }

    private fun pump() {
        handler.removeCallbacks(pumpLater)
        if (!sdkReady || inFlight != null) {
            return
        }
        val phone = BatteryStore.readPhone(app)
        val payload = SyncPolicy.phonePayload(phone.percent, phone.charging) ?: return
        val now = clock()
        if (now < quietUntil) {
            handler.postDelayed(pumpLater, quietUntil - now)
            return
        }
        val target = nextTarget(watch, watchTarget(now)) ?: return
        val connected = target.deviceIdentifier in connectedIds

        val watchDue = when {
            watch.requested -> true
            !connected && now - lastHeardAt > SyncPolicy.STALE_MS ->
                now - watch.attemptedAt >= SyncPolicy.OFFLINE_RETRY_MS
            now < watch.retryAt() -> false
            SyncPolicy.needsDelivery(payload, watch.delivered, watch.deliveredAt, now) -> true
            else -> watchReadingStale() && now - watch.attemptedAt >= SyncPolicy.staleBackoff(unanswered)
        }
        if (watchDue) {
            watch.requested = false
            send(InFlight(target, watchApp, payload, connected))
            return
        }

        if (now < watch.retryAt() && connected && watch.failures > 0) {
            schedulePump(watch.retryAt() - now)
        }
        if (now < field.retryAt() || !SyncPolicy.needsDelivery(payload, field.delivered, field.deliveredAt, now)) {
            return
        }
        val preferred = devices.firstOrNull { it.deviceIdentifier in connectedIds && it.deviceIdentifier == target.deviceIdentifier }
            ?: devices.firstOrNull { it.deviceIdentifier in connectedIds }
            ?: return
        val fieldTarget = nextTarget(field, preferred) ?: return
        if (now < fieldHoldUntil) {
            schedulePump(fieldHoldUntil - now)
            return
        }
        send(InFlight(fieldTarget, fieldApp, payload, true))
    }

    private fun schedulePump(delay: Long) {
        handler.removeCallbacks(pumpLater)
        handler.postDelayed(pumpLater, delay)
    }

    /** With several connected devices, move on to the next one after a failure. */
    private fun nextTarget(state: Delivery, preferred: IQDevice?): IQDevice? {
        if (preferred == null || preferred.deviceIdentifier !in state.tried) {
            return preferred
        }
        return devices.firstOrNull { it.deviceIdentifier in connectedIds && it.deviceIdentifier !in state.tried }
            ?: preferred
    }

    private fun watchTarget(now: Long): IQDevice? {
        val heard = devices.firstOrNull { it.deviceIdentifier == lastHeardId }
        if (heard != null && (lastHeardId in connectedIds || now - lastHeardAt <= SyncPolicy.STALE_MS)) {
            return heard
        }
        devices.firstOrNull { it.deviceIdentifier in connectedIds }?.let { return it }
        // Garmin Connect sometimes reports a reachable watch as disconnected.
        return heard ?: devices.singleOrNull()
    }

    private fun delivery(iqApp: IQApp) = if (iqApp === watchApp) watch else field

    private fun send(message: InFlight) {
        inFlight = message
        delivery(message.iqApp).attemptedAt = clock()
        handler.postDelayed(sendTimeout, SyncPolicy.SEND_TIMEOUT_MS)
        try {
            connectIQ.sendMessage(message.device, message.iqApp, message.payload) { _, _, status ->
                handler.post { onSendFinished(message, status == ConnectIQ.IQMessageStatus.SUCCESS) }
            }
        } catch (_: InvalidStateException) {
            onSendFinished(message, delivered = false)
        } catch (_: ServiceUnavailableException) {
            onSendFinished(message, delivered = false)
        }
    }

    private fun clearInFlight() {
        inFlight = null
        handler.removeCallbacks(sendTimeout)
    }

    private fun onSendFinished(sent: InFlight, delivered: Boolean) {
        if (inFlight !== sent) {
            return
        }
        clearInFlight()
        val now = clock()
        val state = delivery(sent.iqApp)
        quietUntil = maxOf(quietUntil, now + SyncPolicy.GAP_MS)
        if (delivered) {
            state.delivered = sent.payload
            state.deliveredAt = now
            state.failures = 0
            state.tried.clear()
            if (state === watch) {
                if (unanswered == 0 || now - unansweredAt >= SyncPolicy.CHECK_MS) {
                    unanswered++
                    unansweredAt = now
                }
                fieldHoldUntil = now + SyncPolicy.ANSWER_WAIT_MS
            }
        } else if (sent.connected && hasOtherTarget(state, sent)) {
            state.tried += sent.device.deviceIdentifier
            state.requested = true
        } else if (sent.connected) {
            state.tried.clear()
            state.failures++
            if (state === field && state.failures < 3) {
                // The data field is optional. Retry it slowly.
                state.failures = 3
            }
        }
        updateStatus()
        if (state === watch && !delivered && SyncPolicy.shouldResetLink(watch.failures) && resetSdk()) {
            return
        }
        pump()
    }

    private fun hasOtherTarget(state: Delivery, sent: InFlight): Boolean {
        return connectedIds.any { it != sent.device.deviceIdentifier && it !in state.tried }
    }

    private fun clearStall() {
        watch.failures = 0
        field.failures = 0
        watch.tried.clear()
        field.tried.clear()
        unanswered = 0
    }

    private fun resetSdk(): Boolean {
        val now = clock()
        if (resetting || (lastResetAt != 0L && now - lastResetAt < SyncPolicy.RESET_COOLDOWN_MS)) {
            return false
        }
        lastResetAt = now
        resetting = true
        shutdownSdk()
        updateStatus()
        handler.postDelayed({
            resetting = false
            lastRecoverAt = clock()
            initializeSdk()
        }, RETRY_MS)
        return true
    }

    private fun initializeSdk() {
        try {
            connectIQ.initialize(app, false, sdkListener)
        } catch (_: Exception) {
            sdkReady = false
            initError = "Could not connect to Garmin Connect"
            updateStatus()
        }
    }

    /** Each initialize() registers another receiver, so release the old one first. */
    private fun shutdownSdk() {
        val wasResetting = resetting
        resetting = true
        sdkReady = false
        clearInFlight()
        try {
            connectIQ.shutdown(app)
        } catch (_: Exception) {
        }
        resetting = wasResetting
    }

    private fun reconnect() {
        val now = clock()
        if (sdkReady || resetting || now - lastRecoverAt < RETRY_MS) {
            return
        }
        lastRecoverAt = now
        handler.removeCallbacks(reconnectLater)
        shutdownSdk()
        updateStatus()
        initializeSdk()
    }

    private fun noteHeard(device: IQDevice, now: Long) {
        lastHeardId = device.deviceIdentifier
        lastHeardAt = now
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
        if (!sdkReady || refreshing) {
            return
        }
        refreshing = true
        try {
            devices = try {
                connectIQ.knownDevices ?: emptyList()
            } catch (_: InvalidStateException) {
                devices
            } catch (_: ServiceUnavailableException) {
                devices
            }
            for (device in devices) {
                try {
                    connectIQ.registerForDeviceEvents(device, deviceListener)
                } catch (_: InvalidStateException) {
                }
                for (iqApp in apps) {
                    try {
                        connectIQ.registerForAppEvents(device, iqApp, messageListener)
                    } catch (_: InvalidStateException) {
                    } catch (_: ServiceUnavailableException) {
                    }
                }
            }
            val nowConnected = devices.filter { deviceConnected(it) }.map { it.deviceIdentifier }.toSet()
            if ((nowConnected - connectedIds).isNotEmpty()) {
                // Give a fresh Bluetooth link a moment before the first send.
                quietUntil = maxOf(quietUntil, clock() + SyncPolicy.RECONNECT_DELAY_MS)
                watch.requested = true
                watch.failures = 0
                unanswered = 0
            }
            connectedIds = nowConnected
            val named = devices.firstOrNull { it.deviceIdentifier == lastHeardId }
                ?: devices.firstOrNull { it.deviceIdentifier in connectedIds }
                ?: devices.firstOrNull()
            if (named != null) {
                saveWatchName(named)
            }
        } finally {
            refreshing = false
        }
        updateStatus()
    }

    private fun updateStatus() {
        val status = when {
            !sdkReady -> initError ?: "Reconnecting to Garmin Connect"
            devices.isEmpty() -> "No Garmin device paired in Garmin Connect"
            connectedIds.isEmpty() && (lastHeardAt == 0L || clock() - lastHeardAt > SyncPolicy.STALE_MS) ->
                "Paired, waiting for the watch"
            SyncPolicy.shouldAskToRestart(
                if (devices.size == 1 || lastHeardId in connectedIds) watch.failures else 0,
                if (watchReadingStale()) unanswered else 0,
                BatteryStore.watchUpdatedAt(app) != 0L
            ) ->
                RESTART_HINT
            watch.failures > 0 -> "Phone battery was not delivered. Trying again."
            watchReadingStale() -> "Watch connected, waiting for a new reading"
            else -> "Watch connected"
        }
        if (status != BatteryStore.status(app)) {
            BatteryStore.setStatus(app, status)
        }
    }

    private fun watchReadingStale(): Boolean = SyncPolicy.isStale(BatteryStore.watchUpdatedAt(app), clock())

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
        private const val RETRY_MS = 5 * 1000L
        const val RESTART_HINT =
            "Garmin Connect stopped passing watch updates. Force stop Garmin Connect in Android settings, then open it again."
    }
}
