package me.kavishdevar.librepods.utils

object EarDetectionPolicy {
    /**
     * Pause on ear removal must always be allowed when ear detection is enabled,
     * regardless of Smart Routing local/remote ownership (allowLocalAudio).
     */
    fun shouldPause(
        earDetectionEnabled: Boolean,
        previousInEar: List<Boolean>,
        newInEar: List<Boolean>,
        allowLocalAudio: Boolean
    ): Boolean {
        if (!earDetectionEnabled) return false
        return newInEar != previousInEar && newInEar.any { !it }
    }
}
