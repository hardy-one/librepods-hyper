package me.kavishdevar.librepods.presentation.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PremiumCalculatorTest {
    private val now = 1_700_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun fossUpgradedGrantsPremiumOnFossBuild() {
        val status = computeEffectivePremium(
            fossUpgraded = true,
            expiryMillis = 0L,
            playBillingPremium = false,
            playBuild = false,
            nowMillis = now,
        )
        assertTrue(status.isPremium)
        assertEquals(0L, status.timeUntilFossExpiryMillis)
        assertNull(status.persistExpiryMillis)
        assertFalse(status.clearExpiredPremium)
    }

    @Test
    fun fossNotUpgradedIsNotPremium() {
        val status = computeEffectivePremium(
            fossUpgraded = false,
            expiryMillis = 0L,
            playBillingPremium = false,
            playBuild = false,
            nowMillis = now,
        )
        assertFalse(status.isPremium)
    }

    @Test
    fun fossConfirmedBillingEntitlementIsPremium() {
        val status = computeEffectivePremium(
            fossUpgraded = false,
            expiryMillis = 0L,
            playBillingPremium = true,
            playBuild = false,
            nowMillis = now,
        )
        assertTrue(status.isPremium)
    }

    @Test
    fun playBillingPurchaseIsPremium() {
        val status = computeEffectivePremium(
            fossUpgraded = false,
            expiryMillis = 0L,
            playBillingPremium = true,
            playBuild = true,
            nowMillis = now,
        )
        assertTrue(status.isPremium)
        assertEquals(0L, status.timeUntilFossExpiryMillis)
        assertNull(status.persistExpiryMillis)
    }

    @Test
    fun playBuildDoesNotTreatFossUpgradeAsPermanentDeferringToMigrationExpiry() {
        val status = computeEffectivePremium(
            fossUpgraded = true,
            expiryMillis = 0L,
            playBillingPremium = false,
            playBuild = true,
            nowMillis = now,
        )
        assertTrue(status.isPremium)
        assertEquals(28 * day, status.timeUntilFossExpiryMillis)
        assertEquals(now + 28 * day, status.persistExpiryMillis)
        assertFalse(status.clearExpiredPremium)
    }

    @Test
    fun playBillingWinsOverLegacyFossFlagWithoutCreatingMigrationExpiry() {
        val status = computeEffectivePremium(
            fossUpgraded = true,
            expiryMillis = 0L,
            playBillingPremium = true,
            playBuild = true,
            nowMillis = now,
        )
        assertTrue(status.isPremium)
        assertEquals(0L, status.timeUntilFossExpiryMillis)
        assertNull(status.persistExpiryMillis)
    }

    @Test
    fun activeTemporaryPremiumIsNotExpired() {
        val expiry = now + 3 * day
        val status = computeEffectivePremium(
            fossUpgraded = false,
            expiryMillis = expiry,
            playBillingPremium = false,
            playBuild = true,
            nowMillis = now,
        )
        assertTrue(status.isPremium)
        assertEquals(3 * day, status.timeUntilFossExpiryMillis)
        assertFalse(status.clearExpiredPremium)
        assertNull(status.persistExpiryMillis)
    }

    @Test
    fun activeTemporaryPremiumWorksOnFossBuildToo() {
        val expiry = now + 2 * day
        val status = computeEffectivePremium(
            fossUpgraded = false,
            expiryMillis = expiry,
            playBillingPremium = false,
            playBuild = false,
            nowMillis = now,
        )
        assertTrue(status.isPremium)
        assertEquals(2 * day, status.timeUntilFossExpiryMillis)
        assertFalse(status.clearExpiredPremium)
    }

    @Test
    fun expiredTemporaryPremiumClearsFlagsAndDoesNotMigrateAgain() {
        val status = computeEffectivePremium(
            fossUpgraded = true,
            expiryMillis = now - 1,
            playBillingPremium = false,
            playBuild = true,
            nowMillis = now,
        )
        assertFalse(status.isPremium)
        assertEquals(0L, status.timeUntilFossExpiryMillis)
        assertTrue(status.clearExpiredPremium)
        assertNull(status.persistExpiryMillis)
    }

    @Test
    fun expiryExactlyAtNowIsExpired() {
        val status = computeEffectivePremium(
            fossUpgraded = false,
            expiryMillis = now,
            playBillingPremium = false,
            playBuild = true,
            nowMillis = now,
        )
        assertFalse(status.isPremium)
        assertTrue(status.clearExpiredPremium)
    }

    @Test
    fun expiredTemporaryPremiumStillHonorsActivePlayBilling() {
        val status = computeEffectivePremium(
            fossUpgraded = false,
            expiryMillis = now - day,
            playBillingPremium = true,
            playBuild = true,
            nowMillis = now,
        )
        assertTrue(status.isPremium)
        assertEquals(0L, status.timeUntilFossExpiryMillis)
        assertTrue(status.clearExpiredPremium)
    }

    @Test
    fun playBuildWithoutAnyEntitlementIsNotPremium() {
        val status = computeEffectivePremium(
            fossUpgraded = false,
            expiryMillis = 0L,
            playBillingPremium = false,
            playBuild = true,
            nowMillis = now,
        )
        assertFalse(status.isPremium)
        assertEquals(0L, status.timeUntilFossExpiryMillis)
        assertNull(status.persistExpiryMillis)
        assertFalse(status.clearExpiredPremium)
    }
}
