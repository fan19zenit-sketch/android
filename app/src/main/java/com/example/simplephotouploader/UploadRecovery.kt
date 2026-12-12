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

/** Give an active camera time for two normal retry intervals, never hold it open indefinitely. */
internal class CameraUploadWindow {
    private var startedAt: Long? = null

    fun hold(now: Long, queued: Boolean, paused: Boolean): Boolean {
        if (!queued) {
            startedAt = null
            return false
        }
        if (paused) return false
        val start = startedAt ?: now.also { startedAt = it }
        return now - start < 90_000L
    }
}
