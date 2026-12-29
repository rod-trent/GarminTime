package com.rodtrent.garmintime

import android.os.SystemClock
import com.rodtrent.garmintime.FakeGarminConnect.Companion.advance
import com.rodtrent.garmintime.FakeGarminConnect.Reply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ConnectBridgeTest {
    private lateinit var app: GarminTimeApp
    private lateinit var gcm: FakeGarminConnect
    private lateinit var bridge: ConnectBridge
    private val clock = { 1_800_000_000_000L + SystemClock.elapsedRealtime() }
    private val status get() = BatteryStore.status(app)

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication() as GarminTimeApp
        gcm = FakeGarminConnect(app)
        bridge = ConnectBridge(app, clock)
    }

    private fun startAndSettle() {
        bridge.start()
        advance(MINUTE)
    }

    @Test
    fun startupSendsOnceToEachAppAndStoresTheWatchReading() {
        startAndSettle()
        assertEquals(listOf("p:80:0"), gcm.watchSends)
        assertEquals(listOf("p:80:0"), gcm.fieldSends)
        assertEquals(60, BatteryStore.watchPercent(app))
        assertTrue(BatteryStore.watchCharging(app))
        assertEquals("Watch connected", status)
    }

    @Test
    fun slowAnswersDoNotStartALoop() {
        gcm.answerDelayMs = 25_000
        bridge.start()
        advance(10 * MINUTE)
        assertEquals(1, gcm.watchSends.size)
    }

    @Test
    fun answersSlowerThanFourSecondsDoNotStartALoop() {
        gcm.answerDelayMs = 6_000
        bridge.start()
        advance(10 * MINUTE)
        assertEquals(1, gcm.watchSends.size)
    }

    @Test
    fun repeatedReadingsFromAnOpenWatchAppAreNotAnsweredEachTime() {
        startAndSettle()
        gcm.sends.clear()
        repeat(24) {
            gcm.watchSays("w:61:1")
            advance(5_000)
        }
        assertEquals(0, gcm.sends.size)
        assertEquals(61, BatteryStore.watchPercent(app))
    }

    @Test
    fun aChangeRightAfterASendIsStillDelivered() {
        bridge.start()
        advance(3_500)
        assertEquals(listOf("p:80:0"), gcm.watchSends)
        gcm.setPhoneBattery(79)
        advance(MINUTE)
        assertEquals(listOf("p:80:0", "p:79:0"), gcm.watchSends)
        assertEquals("p:79:0", gcm.fieldSends.last())
    }

    @Test
    fun aFailedWatchSendIsRetriedEvenIfTheFieldSucceeded() {
        startAndSettle()
        gcm.watchReply = Reply.FAILURE
        gcm.setPhoneBattery(79)
        advance(10_000)
        gcm.watchReply = Reply.SUCCESS
        advance(MINUTE)
        assertEquals(listOf("p:80:0", "p:79:0", "p:79:0"), gcm.watchSends)
        assertEquals("Watch connected", status)
    }

    @Test
    fun aSilentDataFieldDoesNotDisturbTheWatch() {
        gcm.fieldReply = Reply.SILENT
        bridge.start()
        advance(10 * MINUTE)
        assertEquals(1, gcm.watchSends.size)
        assertEquals("Watch connected", status)
    }

    @Test
    fun anOutOfRangeWatchIsNotReportedAsAStall() {
        gcm.connected = false
        bridge.start()
        advance(30 * MINUTE)
        assertEquals("Paired, waiting for the watch", status)
        assertTrue(gcm.watchSends.size <= 8)

        gcm.setConnection(true)
        advance(MINUTE)
        assertEquals("Watch connected", status)
    }

    @Test
    fun aSilentLinkAsksForARestartAndRecoversAfterIt() {
        gcm.watchReply = Reply.SILENT
        gcm.fieldReply = Reply.SILENT
        bridge.start()
        advance(30 * MINUTE)
        assertEquals(ConnectBridge.RESTART_HINT, status)
        assertTrue("sent ${gcm.watchSends.size}", gcm.watchSends.size <= 10)

        gcm.watchReply = Reply.SUCCESS
        gcm.fieldReply = Reply.SUCCESS
        gcm.restartGarminConnect()
        advance(MINUTE)
        assertEquals("Watch connected", status)
    }

    @Test
    fun missingAnswersFromAKnownWatchAskForARestart() {
        startAndSettle()
        gcm.watchAnswers = false
        advance(60 * MINUTE)
        assertEquals(ConnectBridge.RESTART_HINT, status)

        gcm.watchSays("w:90:1")
        advance(1_000)
        assertEquals("Watch connected", status)
    }

    @Test
    fun openingTheAppRequestsOneFreshReading() {
        startAndSettle()
        gcm.sends.clear()
        bridge.start()
        bridge.start()
        advance(MINUTE)
        assertEquals(1, gcm.watchSends.size)
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
