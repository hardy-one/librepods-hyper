package me.kavishdevar.librepods.utils

/**
 * Tracks the last rename actually sent to each AirPods MAC.
 * The "name" preference may already be updated before [AirPodsService.setName] runs,
 * and 0x1D information packets can still report an old hardware name afterwards,
 * so neither source can decide whether a rename packet must be sent.
 */
class RenameSendTracker {
    private val lastSentNames = mutableMapOf<String, String>()

    @Synchronized
    fun shouldSend(mac: String?, requestedName: String): Boolean {
        val normalized = requestedName.trim()
        if (mac.isNullOrBlank() || normalized.isEmpty()) return false
        return lastSentNames[mac.uppercase()] != normalized
    }

    @Synchronized
    fun markSent(mac: String?, name: String) {
        val normalized = name.trim()
        if (mac.isNullOrBlank() || normalized.isEmpty()) return
        lastSentNames[mac.uppercase()] = normalized
    }

    @Synchronized
    fun clear() {
        lastSentNames.clear()
    }
}
