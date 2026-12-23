package me.kavishdevar.librepods.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationAwarenessVolumeGuardTest {
    private val guard = ConversationAwarenessVolumeGuard(timeoutMs = 20_000L)

    @Test
    fun speakingStatusOnlyAcceptsOneAndTwo() {
        assertTrue(ConversationAwarenessVolumeGuard.isSpeakingStatus(1.toByte()))
        assertTrue(ConversationAwarenessVolumeGuard.isSpeakingStatus(2.toByte()))
        assertFalse(ConversationAwarenessVolumeGuard.isSpeakingStatus(6.toByte()))
        assertFalse(ConversationAwarenessVolumeGuard.isSpeakingStatus(0.toByte()))
        assertFalse(ConversationAwarenessVolumeGuard.isSpeakingStatus(5.toByte()))
    }

    @Test
    fun nonSpeakingStatusesOtherThanSixEightNineAlsoRelease() {
        guard.onStatus(1.toByte(), 15, 0L)
        // Status 0 or 4 were previously ignored and left volume stuck low.
        assertEquals(15, guard.onStatus(0.toByte(), 4, 1_000L))
        assertFalse(guard.isActive)

        guard.onStatus(2.toByte(), 12, 2_000L)
        assertEquals(12, guard.onStatus(5.toByte(), 3, 2_100L))
        assertFalse(guard.isActive)
    }

    @Test
    fun repeatedSpeakingStatusDoesNotOverwriteBaselineWithDuckedVolume() {
        guard.onStatus(1.toByte(), 15, 0L)
        // Second status arrives after Android volume already dropped to 6.
        assertNull(guard.onStatus(2.toByte(), 6, 200L))
        assertEquals(15, guard.onStatus(6.toByte(), 6, 1_000L))
    }

    @Test
    fun processRestartRestoresPersistedBaselineOnlyWhenHigherThanCurrent() {
        assertEquals(15, guard.restoreSavedBaseline(15, 4))
        assertNull(guard.restoreSavedBaseline(6, 12))
        assertNull(guard.restoreSavedBaseline(null, 4))
    }

    @Test
    fun guardLevelStatusRoutingMatchesSpeakingAndNonSpeaking() {
        guard.onStatus(1.toByte(), 15, 0L)
        assertEquals(15, guard.onStatus(2.toByte(), 5, 500L).let {
            // Second speaking packet does not overwrite baseline, so explicit end restores 15.
            guard.onStatus(6.toByte(), 5, 1_000L)
        })
    }

    @Test
    fun manualEndRestoresImmediatelyAndSuppressesReduckUntilSpeechEnds() {
        guard.onStatus(1.toByte(), 15, 0L)
        assertEquals(15, guard.endManually(5))
        assertFalse(guard.isActive)
        assertTrue(guard.isManualEndLatched)
        // Continuous speech still active after pressing stem to end conversation.
        assertNull(guard.onStatus(1.toByte(), 15, 500L))
        assertNull(guard.onStatus(2.toByte(), 15, 1_000L))
        // Speech ends -> latch resets so a fresh conversation ducks again.
        assertNull(guard.onStatus(6.toByte(), 15, 2_000L))
        assertFalse(guard.isManualEndLatched)
        guard.onStatus(1.toByte(), 15, 3_000L)
        assertEquals(15, guard.onStatus(6.toByte(), 5, 4_000L))
    }

    @Test
    fun manualEndWhenIdleIsNoop() {
        assertNull(guard.endManually(10))
    }

    @Test
    fun timeoutReleasesOnlyAfterDeadline() {
        guard.onStatus(1.toByte(), 15, 1_000L)
        assertNull(guard.onTimeout(5, 20_999L))
        assertTrue(guard.isActive)
        assertEquals(15, guard.onTimeout(5, 21_000L))
        assertFalse(guard.isActive)
    }

    @Test
    fun newSpeechExtendsTimeoutDeadline() {
        guard.onStatus(1.toByte(), 15, 1_000L)
        guard.onStatus(1.toByte(), 5, 19_000L)
        assertNull(guard.onTimeout(5, 21_000L))
        assertEquals(15, guard.onTimeout(5, 39_000L))
    }

    @Test
    fun releaseWhenUserTurnedVolumeUpDoesNotLowerIt() {
        guard.onStatus(1.toByte(), 10, 0L)
        // User manually raised volume to 16 during the conversation.
        assertNull(guard.release(16))
        assertFalse(guard.isActive)
    }

    @Test
    fun targetForDuckRelativeVsMaxCap() {
        guard.onStatus(1.toByte(), 10, 0L)
        assertEquals(4, guard.targetForDuck(10, maxVolume = 25, volumePercent = 43, relative = true))
        // Non-relative caps only if current volume is above the ceiling.
        assertEquals(6, guard.targetForDuck(10, maxVolume = 15, volumePercent = 40, relative = false))
        guard.release(6)
        guard.onStatus(1.toByte(), 4, 2_000L)
        assertEquals(4, guard.targetForDuck(4, maxVolume = 15, volumePercent = 40, relative = false))
    }

    @Test
    fun defaultConversationAwarenessVolume43AppliesToRelativeAndAbsoluteDucking() {
        guard.onStatus(1.toByte(), 15, 0L)
        assertEquals(6, guard.targetForDuck(15, maxVolume = 25, volumePercent = 43, relative = true))
        assertEquals(10, guard.targetForDuck(15, maxVolume = 25, volumePercent = 43, relative = false))
        assertEquals(15, guard.targetForDuck(15, maxVolume = 25, volumePercent = 100, relative = true))
        assertEquals(0, guard.targetForDuck(15, maxVolume = 25, volumePercent = 0, relative = true))
        guard.release(15)
        guard.onStatus(1.toByte(), 30, 1_000L)
        assertEquals(25, guard.targetForDuck(30, maxVolume = 25, volumePercent = 100, relative = true))
    }

    @Test
    fun targetForDuckIsNullWhenIdleAndClampsOutOfRangePercent() {
        assertNull(guard.targetForDuck(15, maxVolume = 25, volumePercent = 43, relative = true))
        guard.onStatus(1.toByte(), 30, 0L)
        assertEquals(25, guard.targetForDuck(30, maxVolume = 25, volumePercent = 150, relative = true))
        assertEquals(0, guard.targetForDuck(30, maxVolume = 25, volumePercent = -10, relative = false))
    }
}
