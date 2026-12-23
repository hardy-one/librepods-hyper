package me.kavishdevar.librepods.utils

import org.json.JSONObject

/**
 * Keeps AirPods identity per Bluetooth MAC so switching between several paired AirPods
 * never displays or re-applies a previous device's cached name/model metadata.
 */
class PerDeviceNameCache {
    data class Entry(
        val name: String,
        val modelNumber: String = "",
        val serialNumber: String = ""
    )

    private val entries = mutableMapOf<String, Entry>()
    private var activeMac: String? = null

    val currentMac: String? get() = activeMac

    /**
     * Switch active device. If this MAC is not tracked yet, [btName] is used immediately
     * and any stale global model metadata is cleared by the caller.
     * Returns (nameToShow, isNewOrDifferentMac, knownModelNumber).
     */
    @Synchronized
    fun onDeviceConnected(mac: String, btName: String?, lastKnownModelNumber: String = ""): Triple<String, Boolean, String> {
        val changed = activeMac != mac
        activeMac = mac
        val normalizedBt = btName?.trim().orEmpty()
        val fallbackModel = if (changed) "" else lastKnownModelNumber
        val entry = entries[mac]
        if (entry != null) {
            val nextModel = entry.modelNumber.ifEmpty { fallbackModel }
            if (nextModel != entry.modelNumber) entries[mac] = entry.copy(modelNumber = nextModel)
            return Triple(entry.name, changed, nextModel)
        }
        val initialName = normalizedBt.ifEmpty { "AirPods" }
        entries[mac] = Entry(name = initialName, modelNumber = fallbackModel)
        return Triple(initialName, changed, fallbackModel)
    }

    /**
     * Accept device information (0x1D) only for the currently active MAC.
     * Returns false when ignored so the caller must not touch global state.
     */
    @Synchronized
    fun onDeviceInformation(mac: String, name: String, modelNumber: String, serialNumber: String): Boolean {
        if (mac != activeMac) return false
        val cleanName = name.trim()
        val previous = entries[mac]
        val resolvedName = cleanName.ifEmpty { previous?.name ?: "AirPods" }
        entries[mac] = Entry(
            name = resolvedName,
            modelNumber = modelNumber.ifEmpty { previous?.modelNumber ?: "" },
            serialNumber = serialNumber.ifEmpty { previous?.serialNumber ?: "" }
        )
        return true
    }

    @Synchronized
    fun onRenamed(name: String): Boolean {
        val mac = activeMac ?: return false
        val clean = name.trim()
        if (clean.isEmpty()) return false
        val prev = entries[mac]
        entries[mac] = Entry(name = clean, modelNumber = prev?.modelNumber ?: "", serialNumber = prev?.serialNumber ?: "")
        return true
    }

    @Synchronized
    fun clearSession() {
        activeMac = null
    }

    @Synchronized
    fun toJson(): String {
        val root = JSONObject()
        entries.forEach { (mac, entry) ->
            val obj = JSONObject()
                .put("name", entry.name)
                .put("model", entry.modelNumber)
                .put("serial", entry.serialNumber)
            root.put(mac, obj)
        }
        return root.toString()
    }

    companion object {
        fun fromJson(raw: String?): PerDeviceNameCache {
            val cache = PerDeviceNameCache()
            if (raw.isNullOrBlank()) return cache
            return try {
                val root = JSONObject(raw)
                val keys = root.keys()
                while (keys.hasNext()) {
                    val mac = keys.next()
                    val obj = root.optJSONObject(mac) ?: continue
                    val name = obj.optString("name", "").trim()
                    if (name.isNotEmpty()) {
                        cache.entries[mac] = Entry(
                            name = name,
                            modelNumber = obj.optString("model", ""),
                            serialNumber = obj.optString("serial", "")
                        )
                    }
                }
                cache
            } catch (_: Exception) {
                cache
            }
        }
    }
}
