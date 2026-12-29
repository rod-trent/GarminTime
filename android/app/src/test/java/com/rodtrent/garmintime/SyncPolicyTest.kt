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
    fun unchangedReadingWaitsForTheRefreshInterval() {
        assertFalse(SyncPolicy.needsDelivery("p:80:1", "p:80:1", 0L, 60_000L))
        assertTrue(SyncPolicy.needsDelivery("p:80:1", "p:80:1", 0L, SyncPolicy.REFRESH_MS))
        assertTrue(SyncPolicy.needsDelivery("p:81:1", "p:80:1", 0L, 1_000L))
        assertTrue(SyncPolicy.needsDelivery("p:80:1", null, 0L, 1_000L))
    }

    @Test
    fun backoffGrowsAndIsCapped() {
        assertEquals(0L, SyncPolicy.backoff(0))
        assertTrue(SyncPolicy.backoff(2) > SyncPolicy.backoff(1))
        assertEquals(SyncPolicy.backoff(6), SyncPolicy.backoff(50))
    }

    @Test
    fun restartHintNeedsRepeatedTrouble() {
        assertFalse(SyncPolicy.shouldAskToRestart(1, 1, true))
        assertTrue(SyncPolicy.shouldAskToRestart(SyncPolicy.FAILURES_BEFORE_HINT, 0, false))
        assertTrue(SyncPolicy.shouldAskToRestart(0, SyncPolicy.UNANSWERED_BEFORE_HINT, true))
        // A watch app that was never opened has not started reporting yet.
        assertFalse(SyncPolicy.shouldAskToRestart(0, SyncPolicy.UNANSWERED_BEFORE_HINT, false))
    }
}
