package com.rodtrent.garmintime

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import com.garmin.android.apps.connectmobile.connectiq.IConnectIQService
import com.garmin.android.connectiq.ConnectIQ
import com.garmin.android.connectiq.IQApp
import com.garmin.android.connectiq.IQDevice
import com.garmin.android.connectiq.IQMessage
import com.garmin.monkeybrains.serialization.Serializer
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/**
 * Stands in for Garmin Connect and the watch behind the real Connect IQ SDK.
 * It answers the SDK's service calls and sends the same broadcasts Garmin Connect sends.
 */
class FakeGarminConnect(private val context: Application) : IConnectIQService.Stub() {
    enum class Reply { SUCCESS, FAILURE, SILENT }

    val device = IQDevice(42L, "fenix 7")
    var connected = true
    var watchReply = Reply.SUCCESS
    var fieldReply = Reply.SUCCESS
    var watchAnswers = true
    var ackDelayMs = 1_000L
    var answerDelayMs = 2_000L
    var watchPayload = "w:60:1"

    val sends = mutableListOf<Pair<String, String>>()
    val watchSends get() = sends.filter { it.first == AppIds.WATCH_APP }.map { it.second }
    val fieldSends get() = sends.filter { it.first == AppIds.DATA_FIELD }.map { it.second }
    private val registered = mutableSetOf<String>()
    private val handler = Handler(Looper.getMainLooper())

    init {
        val field = ConnectIQ::class.java.getDeclaredField("sInstance")
        field.isAccessible = true
        field.set(null, null)
        val info = PackageInfo().apply {
            packageName = PACKAGE
            @Suppress("DEPRECATION")
            versionCode = 20000
        }
        shadowOf(context.packageManager).installPackage(info)
        shadowOf(context).setComponentNameAndServiceForBindService(
            ComponentName(PACKAGE, "$PACKAGE.connectiq.ConnectIQService"), this
        )
        setPhoneBattery(80)
    }

    override fun getKnownDevices(): List<IQDevice> = listOf(device)
    override fun getConnectedDevices(): List<IQDevice> = if (connected) listOf(device) else emptyList()
    override fun getLinkedCompanionDevices(): List<IQDevice> = emptyList()
    override fun getStatus(device: IQDevice): Int = status().ordinal
    override fun getPartNumber(device: IQDevice): String = "006-B3906-00"
    override fun openStore(id: String?): Boolean = false
    override fun openApplication(pkg: String?, action: String?, device: IQDevice?, app: IQApp?) {}
    override fun sendImage(message: IQMessage?, device: IQDevice?, app: IQApp?) {}
    override fun registerAppWithBindingService(id: String?, pkg: String?, action: String?) {}
    override fun unregisterAppWithBindingService(id: String?, pkg: String?) {}

    override fun getApplicationInfo(pkg: String, action: String, device: IQDevice, id: String) {
        handler.post {
            broadcast(action) {
                putExtra(ConnectIQ.EXTRA_APPLICATION_ID, id)
                putExtra(ConnectIQ.EXTRA_APPLICATION_VERSION, 1)
            }
        }
    }

    override fun registerApp(app: IQApp, action: String, pkg: String) {
        registered += app.applicationId
    }

    override fun unregisterApp(app: IQApp, pkg: String) {
        registered -= app.applicationId
    }

    override fun sendTransientMessage(message: IQMessage, device: IQDevice, app: IQApp) =
        sendMessage(message, device, app)

    override fun sendMessage(message: IQMessage, device: IQDevice, app: IQApp) {
        val id = app.applicationId
        sends += id to Serializer.deserialize(message.messageData).first().toJava().toString()
        val isWatch = id == AppIds.WATCH_APP
        val reply = if (isWatch) watchReply else fieldReply
        if (reply == Reply.SILENT || !connected) return
        handler.postDelayed({
            broadcast(message.notificationAction) {
                putExtra(ConnectIQ.EXTRA_APPLICATION_ID, id)
                putExtra(ConnectIQ.EXTRA_STATUS, if (reply == Reply.SUCCESS) 0 else 1)
            }
        }, ackDelayMs)
        if (isWatch && reply == Reply.SUCCESS && watchAnswers) {
            handler.postDelayed({ watchSays(watchPayload) }, answerDelayMs)
        }
    }

    fun watchSays(payload: String) {
        if (AppIds.WATCH_APP !in registered) return
        broadcast(ConnectIQ.INCOMING_MESSAGE) {
            putExtra(ConnectIQ.EXTRA_REMOTE_APPLICATION, IQApp(AppIds.WATCH_APP))
            putExtra(ConnectIQ.EXTRA_PAYLOAD, Serializer.serialize(payload))
        }
    }

    fun setConnection(up: Boolean) {
        connected = up
        broadcast(ConnectIQ.DEVICE_STATUS) { putExtra(ConnectIQ.EXTRA_STATUS, status().ordinal) }
    }

    fun setPhoneBattery(percent: Int) {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        shadowOf(manager).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, percent)
        shadowOf(manager).setIsCharging(false)
        context.sendBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED))
    }

    /** Garmin Connect's process dies and Android binds to it again. */
    fun restartGarminConnect() {
        val connections = shadowOf(context).boundServiceConnections.toList()
        val name = ComponentName(PACKAGE, "$PACKAGE.connectiq.ConnectIQService")
        registered.clear()
        connections.forEach { it.onServiceDisconnected(name) }
        advance(10_000)
        shadowOf(context).boundServiceConnections.toList().forEach { it.onServiceConnected(name, this) }
        advance(1_000)
    }

    private fun status() =
        if (connected) IQDevice.IQDeviceStatus.CONNECTED else IQDevice.IQDeviceStatus.NOT_CONNECTED

    private fun broadcast(action: String, fill: Intent.() -> Unit) {
        val intent = Intent(action).putExtra(ConnectIQ.EXTRA_REMOTE_DEVICE, device)
        intent.fill()
        context.sendBroadcast(intent)
    }

    companion object {
        const val PACKAGE = "com.garmin.android.apps.connectmobile"

        fun advance(ms: Long) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        }
    }
}
