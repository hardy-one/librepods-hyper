package me.kavishdevar.librepods.presentation.settings

/**
 * Result of evaluating whether the user currently has an effective Premium entitlement.
 *
 * [clearExpiredPremium] tells the caller to remove the stale `premium_expiry_time` /
 * `foss_upgraded` pairs from SharedPreferences, and [persistExpiryMillis] tells it to
 * write the one-time migration expiry back. Keeping these decisions in one pure function
 * guarantees that every ViewModel derives the same effective state from the same inputs.
 */
data class PremiumStatus(
    val isPremium: Boolean,
    val timeUntilFossExpiryMillis: Long = 0L,
    val persistExpiryMillis: Long? = null,
    val clearExpiredPremium: Boolean = false,
)

private const val FOSS_PLAY_MIGRATION_DURATION_MILLIS = 28L * 24 * 60 * 60 * 1000

/**
 * Unified Premium calculation used by [AirPodsViewModel][me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel],
 * [AppSettingsViewModel][me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel] and
 * [PurchaseViewModel][me.kavishdevar.librepods.presentation.viewmodel.PurchaseViewModel].
 *
 * Precedence:
 * 1. A stored temporary expiry (`premium_expiry_time`) wins while it is still in the future.
 *    Once expired it is cleared and cannot grant Premium again.
 * 2. FOSS builds use `foss_upgraded` (or a confirmed billing entitlement) as the base entitlement.
 * 3. Play builds use the Play Billing entitlement as the authoritative source and ignore
 *    `foss_upgraded` as a permanent entitlement. The only exception is the one-time migration
 *    for users who accidentally bought FOSS Premium on a Play build: when there is no stored
 *    expiry yet and Play Billing is not active, grant a 28-day temporary entitlement.
 */
fun computeEffectivePremium(
    fossUpgraded: Boolean,
    expiryMillis: Long,
    playBillingPremium: Boolean,
    playBuild: Boolean,
    nowMillis: Long,
): PremiumStatus {
    if (expiryMillis > 0L) {
        if (expiryMillis > nowMillis) {
            return PremiumStatus(
                isPremium = true,
                timeUntilFossExpiryMillis = expiryMillis - nowMillis,
            )
        }
        return PremiumStatus(
            isPremium = (if (playBuild) playBillingPremium else fossUpgraded || playBillingPremium),
            timeUntilFossExpiryMillis = 0L,
            clearExpiredPremium = true,
        )
    }

    if (!playBuild) {
        return PremiumStatus(
            isPremium = fossUpgraded || playBillingPremium,
            timeUntilFossExpiryMillis = 0L,
        )
    }

    if (playBillingPremium) {
        return PremiumStatus(
            isPremium = true,
            timeUntilFossExpiryMillis = 0L,
        )
    }

    if (fossUpgraded) {
        val newExpiry = nowMillis + FOSS_PLAY_MIGRATION_DURATION_MILLIS
        return PremiumStatus(
            isPremium = true,
            timeUntilFossExpiryMillis = FOSS_PLAY_MIGRATION_DURATION_MILLIS,
            persistExpiryMillis = newExpiry,
        )
    }

    return PremiumStatus(
        isPremium = false,
        timeUntilFossExpiryMillis = 0L,
    )
}

/**
 * Keys to remove from SharedPreferences when an expired temporary Premium entitlement is cleared.
 * FOSS builds must never drop `foss_upgraded`: it is the permanent unlock flag, not an expiry.
 * Play builds may also drop the FOSS->Play migration marker because Play Billing is authoritative.
 */
fun expiredPremiumKeysToRemove(playBuild: Boolean): List<String> =
    if (playBuild) {
        listOf("premium_expiry_time", "foss_upgraded")
    } else {
        listOf("premium_expiry_time")
    }
