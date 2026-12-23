package me.kavishdevar.librepods.utils

/**
 * Pure state machine guarding the pre-conversation media volume.
 *
 * Fixes volume getting stuck at the ducked level:
 * - The pre-conversation baseline is only captured when idle, never overwritten
 *   by an already-ducked volume, and can be persisted across process restarts.
 * - Non-speaking statuses, disconnects, timeouts and manual stem-hold termination
 *   all release the baseline.
 * - Manual end latches until speech ends so continuous speech packets do not
 *   immediately re-duck the volume.
 */
class ConversationAwarenessVolumeGuard(
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS
) {
    companion object {
        const val DEFAULT_TIMEOUT_MS = 20_000L
        fun isSpeakingStatus(status: Byte): Boolean = status == 1.toByte() || status == 2.toByte()
    }

    private var activeBaseline: Int? = null
    private var manualEndLatch: Boolean = false
    private var sessionDeadlineMs: Long = 0L

    val isActive: Boolean get() = activeBaseline != null
    val isManualEndLatched: Boolean get() = manualEndLatch

    fun restoreSavedBaseline(persistedBaseline: Int?, currentVolume: Int): Int? =
        persistedBaseline?.takeIf { it > currentVolume }

    fun onStatus(status: Byte, currentVolume: Int, nowMs: Long): Int? =
        if (isSpeakingStatus(status)) onSpeaking(currentVolume, nowMs) else onNonSpeaking(status, currentVolume)

    fun onSpeaking(currentVolume: Int, nowMs: Long): Int? {
        if (manualEndLatch) return null
        sessionDeadlineMs = nowMs + timeoutMs
        if (activeBaseline == null) {
            activeBaseline = currentVolume
        }
        return null
    }

    fun onNonSpeaking(status: Byte, currentVolume: Int): Int? {
        sessionDeadlineMs = 0L
        if (manualEndLatch) {
            manualEndLatch = false
            activeBaseline = null
            return null
        }
        val target = activeBaseline ?: return null
        activeBaseline = null
        return if (currentVolume < target) target else null
    }

    /** Compute the ducked target from the captured baseline. */
    fun targetForDuck(
        currentVolume: Int,
        maxVolume: Int,
        volumePercent: Int,
        relative: Boolean
    ): Int? {
        val base = activeBaseline ?: return null
        val clampedPercent = volumePercent.coerceIn(0, 100)
        val target = if (relative) {
            (base * clampedPercent / 100)
        } else {
            minOf(base, maxVolume * clampedPercent / 100)
        }
        return target.coerceIn(0, maxVolume)
    }

    /** Force-restore volume (manual end, timeout, disconnect, destroy). */
    fun release(currentVolume: Int): Int? {
        val target = activeBaseline
        activeBaseline = null
        sessionDeadlineMs = 0L
        return if (target != null && currentVolume < target) target else null
    }

    /** Manual end via stem press-and-hold: restore and do not re-duck until speech ends. */
    fun endManually(currentVolume: Int): Int? {
        if (activeBaseline == null && !manualEndLatch) return null
        manualEndLatch = true
        return release(currentVolume)
    }

    fun onTimeout(currentVolume: Int, nowMs: Long): Int? {
        if (activeBaseline == null || sessionDeadlineMs == 0L || nowMs < sessionDeadlineMs) return null
        return release(currentVolume)
    }
}
