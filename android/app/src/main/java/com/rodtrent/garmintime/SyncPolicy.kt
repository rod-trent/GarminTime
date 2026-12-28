package com.rodtrent.garmintime

/**
 * Rules for when the phone should talk to the watch.
 *
 * A watch reading that answers our last send is not a reason to send again.
 * Doing that, once a slow Garmin Connect round trip passes the quiet window,
 * turns every reply into another request and can fill the Connect IQ queue.
 */
object SyncPolicy {
    const val REPLY_DELAY_MS = 800L
    const val REPLY_WINDOW_MS = 20_000L
    const val SEND_TIMEOUT_MS = 25_000L
    const val SILENT_SENDS_BEFORE_RESET = 2
    const val SILENT_SENDS_BEFORE_RESTART_HINT = 4

    fun phonePayload(percent: Int, charging: Boolean): String? {
        if (percent < 0) {
            return null
        }
        return "p:$percent:${if (charging) 1 else 0}"
    }

    fun phoneReadingChanged(previous: String?, next: String?): Boolean {
        return next != null && next != previous
    }

    /** True when this watch message started the exchange, so the phone should answer. */
    fun watchSpokeFirst(awaitingWatchReply: Boolean, lastSendAt: Long, now: Long): Boolean {
        if (!awaitingWatchReply) {
            return true
        }
        return now - lastSendAt > REPLY_WINDOW_MS
    }

    fun sendTimedOut(sendInFlight: Boolean, sendStartedAt: Long, now: Long): Boolean {
        return sendInFlight && now - sendStartedAt > SEND_TIMEOUT_MS
    }

    fun shouldResetLink(silentSendCount: Int): Boolean {
        return silentSendCount >= SILENT_SENDS_BEFORE_RESET
    }

    fun shouldAskToRestartGarminConnect(silentSendCount: Int): Boolean {
        return silentSendCount >= SILENT_SENDS_BEFORE_RESTART_HINT
    }
}
