package me.kavishdevar.librepods.utils

import org.json.JSONObject

/** Pure decision helpers for the 0x1D device-information / rename reconciliation loop. */
object RenameReconciliation {
    fun displayName(reportedName: String?, targetName: String?, existingName: String): String =
        targetName?.trim()?.takeIf { it.isNotEmpty() }
            ?: reportedName?.trim()?.takeIf { it.isNotEmpty() }
            ?: existingName

    const val RECENT_SUBMISSION_WINDOW_MS = 5_000L

    fun shouldUpdateDisplayName(
        reportedName: String?,
        cachedName: String?,
        targetName: String?,
        nowMs: Long,
        lastSubmittedAtMs: Long?
    ): Boolean {
        val reported = reportedName?.trim().orEmpty()
        if (reported.isEmpty()) return false
        if (targetName.isNullOrBlank()) return true
        val inProtectionWindow = lastSubmittedAtMs != null &&
            nowMs - lastSubmittedAtMs in 0..RECENT_SUBMISSION_WINDOW_MS
        return reported == targetName.trim() || (!inProtectionWindow && cachedName?.trim() != targetName.trim())
    }

    fun shouldSuppressOldName(
        reportedName: String?,
        targetName: String?,
        cachedName: String?
    ): Boolean = !targetName.isNullOrBlank() &&
        !reportedName.isNullOrBlank() &&
        reportedName.trim() != targetName.trim() &&
        cachedName?.trim() == targetName.trim()
}

object TargetNameStore {
    const val PREF_KEY = "device_target_names_by_mac"

    fun write(json: String?, mac: String?, name: String): String {
        val normalizedMac = mac?.trim()?.uppercase().orEmpty()
        val normalizedName = name.trim()
        if (normalizedMac.isEmpty() || normalizedName.isEmpty()) return json.orEmpty()
        val root = runCatching { JSONObject(json ?: "{}") }.getOrElse { JSONObject() }
        root.put(normalizedMac, normalizedName)
        return root.toString()
    }

    fun read(json: String?, mac: String?): String? {
        val normalizedMac = mac?.trim()?.uppercase().orEmpty()
        if (normalizedMac.isEmpty() || json.isNullOrBlank()) return null
        return runCatching {
            JSONObject(json).optString(normalizedMac, "").takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}

/**
 * Tracks the last rename actually sent to each AirPods MAC.
 * The "name" preference may already be updated before [AirPodsService.setName] runs,
 * and 0x1D information packets can still report an old hardware name afterwards,
 * so neither source can decide whether a rename packet must be sent.
 */
class RenameSendTracker {
    private val lastSentNames = mutableMapOf<String, String>()
    private val compensationCount = mutableMapOf<String, Int>()
    private val confirmedNames = mutableMapOf<String, String>()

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
    fun onUserSubmitted(mac: String?, name: String) {
        val normalized = name.trim()
        if (mac.isNullOrBlank() || normalized.isEmpty()) return
        val key = mac.uppercase()
        lastSentNames.remove(key)
        confirmedNames.remove(key)
        compensationCount.remove(key)
    }

    @Synchronized
    fun clearSession(mac: String?) {
        val key = mac?.trim()?.uppercase() ?: return
        compensationCount.remove(key)
        confirmedNames.remove(key)
    }

    @Synchronized
    fun shouldSendCompensation(mac: String?, targetName: String?, reportedName: String?): Boolean {
        val key = mac?.trim()?.uppercase()
        val target = targetName?.trim()
        if (key.isNullOrEmpty() || target.isNullOrEmpty()) return false
        if (reportedName?.trim() == target) {
            confirmedNames[key] = target
            lastSentNames[key] = target
            compensationCount.remove(key)
            return false
        }
        if (confirmedNames[key] == target) return false
        if ((compensationCount[key] ?: 0) >= 1) return false
        compensationCount[key] = (compensationCount[key] ?: 0) + 1
        lastSentNames[key] = target
        return true
    }

    @Synchronized
    fun clear() {
        lastSentNames.clear()
        compensationCount.clear()
        confirmedNames.clear()
    }
}
