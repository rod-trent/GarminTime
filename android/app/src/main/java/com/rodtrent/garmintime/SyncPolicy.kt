package com.rodtrent.garmintime

/**
 * Timing rules for messages between the phone and the watch.
 *
 * The watch answers every phone message with its own reading. The phone
 * therefore resends an unchanged reading rarely, so a slow or duplicated
 * answer from the watch can never start an endless exchange.
 */
object SyncPolicy {
    /** Quiet gap after any message, so phone and watch messages do not cross. */
    const val GAP_MS = 2_000L
    /** How long to hold the data field message while the watch answers. */
    const val ANSWER_WAIT_MS = 10_000L
    const val SEND_TIMEOUT_MS = 30_000L
    const val CHECK_MS = 60_000L
    /** The watch reports every five minutes. Two missed reports count as stale. */
    const val STALE_MS = 12 * 60_000L
    const val REFRESH_MS = 15 * 60_000L
    const val MANUAL_GAP_MS = 10_000L
    const val RECONNECT_DELAY_MS = 3_000L
    const val OFFLINE_RETRY_MS = 5 * 60_000L
    const val RESET_COOLDOWN_MS = 15 * 60_000L
    const val FAILURES_BEFORE_RESET = 3
    const val FAILURES_BEFORE_HINT = 5
    /** Sends that Garmin Connect accepted without any answer from the watch. */
    const val UNANSWERED_BEFORE_HINT = 4

    private val BACKOFF_MS = longArrayOf(15_000L, 60_000L, 2 * 60_000L, 5 * 60_000L, 10 * 60_000L, 15 * 60_000L)

    fun phonePayload(percent: Int, charging: Boolean): String? {
        if (percent < 0) {
            return null
        }
        return "p:$percent:${if (charging) 1 else 0}"
    }

    fun isStale(updatedAt: Long, now: Long): Boolean {
        return updatedAt == 0L || now - updatedAt > STALE_MS
    }

    /** Wait before trying again after [misses] attempts that did not work. */
    fun backoff(misses: Int): Long {
        if (misses <= 0) {
            return 0L
        }
        return BACKOFF_MS[minOf(misses, BACKOFF_MS.size) - 1]
    }

    /** Wait before asking again when the watch reading is stale. */
    fun staleBackoff(unanswered: Int): Long = backoff(unanswered + 1)

    fun needsDelivery(payload: String, delivered: String?, deliveredAt: Long, now: Long): Boolean {
        return payload != delivered || now - deliveredAt >= REFRESH_MS
    }

    fun shouldResetLink(failures: Int): Boolean = failures >= FAILURES_BEFORE_RESET

    fun shouldAskToRestart(failures: Int, unanswered: Int, everHeard: Boolean): Boolean {
        return failures >= FAILURES_BEFORE_HINT || (everHeard && unanswered >= UNANSWERED_BEFORE_HINT)
    }
}
