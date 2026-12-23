package me.kavishdevar.librepods.presentation.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PremiumExpiryCleanupTest {
    private val now = 1_700_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun fossBuildKeepsPermanentFossUpgradedFlagWhenExpiryExpires() {
        val keys = expiredPremiumKeysToRemove(playBuild = false)
        assertEquals(listOf("premium_expiry_time"), keys)
        assertFalse(keys.contains("foss_upgraded"))
    }

    @Test
    fun playBuildClearsMigrationMarkerTogetherWithExpiry() {
        val keys = expiredPremiumKeysToRemove(playBuild = true)
        assertEquals(listOf("premium_expiry_time", "foss_upgraded"), keys)
    }

    @Test
    fun fossExpiredStatusMatchesPersistedStateAfterCleanup() {
        val status = computeEffectivePremium(
            fossUpgraded = true,
            expiryMillis = now - day,
            playBillingPremium = false,
            playBuild = false,
            nowMillis = now,
        )
        assertTrue(status.clearExpiredPremium)
        // foss_upgraded is kept on FOSS builds, so the computed entitlement stays consistent.
        assertTrue(status.isPremium)
        assertFalse(expiredPremiumKeysToRemove(playBuild = false).contains("foss_upgraded"))
    }

    @Test
    fun fossExpiredWithoutFossUpgradeIsNotPremiumAndDropsOnlyExpiry() {
        val status = computeEffectivePremium(
            fossUpgraded = false,
            expiryMillis = now - day,
            playBillingPremium = false,
            playBuild = false,
            nowMillis = now,
        )
        assertTrue(status.clearExpiredPremium)
        assertFalse(status.isPremium)
        assertEquals(listOf("premium_expiry_time"), expiredPremiumKeysToRemove(playBuild = false))
    }

    @Test
    fun playExpiredMigrationDropsFlagAndDoesNotGrantPermanentPremium() {
        val status = computeEffectivePremium(
            fossUpgraded = true,
            expiryMillis = now - 1,
            playBillingPremium = false,
            playBuild = true,
            nowMillis = now,
        )
        assertTrue(status.clearExpiredPremium)
        assertFalse(status.isPremium)
        assertTrue(expiredPremiumKeysToRemove(playBuild = true).contains("foss_upgraded"))
    }
}
