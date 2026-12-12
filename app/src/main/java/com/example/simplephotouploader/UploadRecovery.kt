package com.example.simplephotouploader

/** Accessed only under UploadCoordinator's mutex. A heartbeat can enqueue work too. */
internal class UploadRecovery {
    private var retryAt = 0L

    fun defer(now: Long, retrySeconds: Long) {
        retryAt = now + retrySeconds * 1_000L
    }

    fun ready(now: Long) = now >= retryAt

    fun remainingSeconds(now: Long) = ((retryAt - now + 999L) / 1_000L).coerceAtLeast(1L)

    fun clear() { retryAt = 0L }
}
