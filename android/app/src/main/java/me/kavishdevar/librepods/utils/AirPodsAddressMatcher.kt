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
        val saved = savedAddress?.trim().orEmpty()
        if (saved.isNotEmpty()) {
            return address != null && address.equals(saved, ignoreCase = true)
        }

        // No saved MAC yet: the confirmed Xiaomi battery address is the strongest hint,
        // followed by the name/alias fallback for first-time pairing.
        if (address != null && confirmedAddress != null &&
            address.equals(confirmedAddress, ignoreCase = true)
        ) return true

        return name?.contains("AirPods", ignoreCase = true) == true ||
            alias?.contains("AirPods", ignoreCase = true) == true
    }
}
