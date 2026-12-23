package me.kavishdevar.librepods.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RenameSendTrackerTest {
    private val macA = "AA:AA:AA:AA:AA:01"
    private val macB = "BB:BB:BB:BB:BB:02"

    @Test
    fun preferenceAlreadyWrittenButEarbudsNotRenamedStillSendsOnce() {
        val tracker = RenameSendTracker()
        assertTrue(tracker.shouldSend(macA, "新的耳机名"))
        tracker.markSent(macA, "新的耳机名")
        assertFalse(tracker.shouldSend(macA, "新的耳机名"))
    }

    @Test
    fun differentNameForSameMacSendsAgainAndOld0x1DNameDoesNotResetSentState() {
        val tracker = RenameSendTracker()
        tracker.markSent(macA, "名字一")
        assertFalse(tracker.shouldSend(macA, "名字一"))
        assertTrue(tracker.shouldSend(macA, "名字二"))
        tracker.markSent(macA, "名字二")
        assertFalse(tracker.shouldSend(macA, "名字二"))
    }

    @Test
    fun perMacStateIsIsolatedAcrossDeviceSwitchesAndReconnects() {
        val tracker = RenameSendTracker()
        tracker.markSent(macA, "耳机甲")
        assertTrue(tracker.shouldSend(macB, "耳机甲"))
        assertFalse(tracker.shouldSend(macA, "耳机甲"))
        tracker.markSent(macB, "耳机乙")
        tracker.clear()
        assertTrue(tracker.shouldSend(macA, "耳机甲"))
    }

    @Test
    fun blankMacOrBlankNameNeverSends() {
        val tracker = RenameSendTracker()
        assertFalse(tracker.shouldSend(null, "耳机"))
        assertFalse(tracker.shouldSend("", "耳机"))
        assertFalse(tracker.shouldSend(macA, "   "))
    }
}
