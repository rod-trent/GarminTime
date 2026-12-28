package com.rodtrent.garmintime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPolicyTest {
    @Test
    fun phonePayloadIncludesChargingFlag() {
        assertEquals("p:64:1", SyncPolicy.phonePayload(64, true))
        assertEquals("p:64:0", SyncPolicy.phonePayload(64, false))
        assertNull(SyncPolicy.phonePayload(-1, false))
    }

    @Test
    fun unchangedPhoneReadingIsNotResent() {
        assertFalse(SyncPolicy.phoneReadingChanged("p:80:1", "p:80:1"))
        assertTrue(SyncPolicy.phoneReadingChanged("p:80:1", "p:81:1"))
        assertTrue(SyncPolicy.phoneReadingChanged(null, "p:80:0"))
        assertFalse(SyncPolicy.phoneReadingChanged("p:80:0", null))
    }

    @Test
    fun replyToOurSendDoesNotStartAnotherSend() {
        val sentAt = 1_000L
        assertFalse(SyncPolicy.watchSpokeFirst(true, sentAt, sentAt + 3_000L))
        assertFalse(SyncPolicy.watchSpokeFirst(true, sentAt, sentAt + SyncPolicy.REPLY_WINDOW_MS))
    }

    @Test
    fun watchReadingOutsideTheReplyWindowIsAnswered() {
        val sentAt = 1_000L
        assertTrue(SyncPolicy.watchSpokeFirst(false, sentAt, sentAt + 1_000L))
        assertTrue(SyncPolicy.watchSpokeFirst(true, sentAt, sentAt + SyncPolicy.REPLY_WINDOW_MS + 1))
    }

    @Test
    fun silentSendTimesOutAndThenAsksForAGarminConnectRestart() {
        assertFalse(SyncPolicy.sendTimedOut(true, 0L, SyncPolicy.SEND_TIMEOUT_MS))
        assertTrue(SyncPolicy.sendTimedOut(true, 0L, SyncPolicy.SEND_TIMEOUT_MS + 1))
        assertFalse(SyncPolicy.sendTimedOut(false, 0L, SyncPolicy.SEND_TIMEOUT_MS + 1))

        assertFalse(SyncPolicy.shouldResetLink(1))
        assertTrue(SyncPolicy.shouldResetLink(2))
        assertFalse(SyncPolicy.shouldAskToRestartGarminConnect(3))
        assertTrue(SyncPolicy.shouldAskToRestartGarminConnect(4))
    }
}
