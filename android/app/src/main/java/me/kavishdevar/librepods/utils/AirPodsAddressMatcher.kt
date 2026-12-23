package me.kavishdevar.librepods.utils

/**
 * Decides whether a Bluetooth device is the user's AirPods for Xiaomi compatibility hooks.
 * Once a MAC is saved, only exact MAC matches are accepted so nearby other AirPods are
 * never suppressed; the name fallback is only valid for the very first connection.
 */
object AirPodsAddressMatcher {
    fun looksLikeAirPods(
        address: String?,
        name: String?,
        alias: String?,
        confirmedAddress: String?,
        savedAddress: String?
    ): Boolean {
        if (address != null && confirmedAddress != null &&
            address.equals(confirmedAddress, ignoreCase = true)
        ) return true

        val saved = savedAddress?.trim().orEmpty()
        if (saved.isNotEmpty()) {
            return address != null && address.equals(saved, ignoreCase = true)
        }

        // No saved MAC yet: allow the name/alias hint only for first-time pairing.
        return name?.contains("AirPods", ignoreCase = true) == true ||
            alias?.contains("AirPods", ignoreCase = true) == true
    }
}
