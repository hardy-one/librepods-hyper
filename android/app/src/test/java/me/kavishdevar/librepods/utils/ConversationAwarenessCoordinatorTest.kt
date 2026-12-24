package me.kavishdevar.librepods.utils

import org.junit.Assert.*
import org.junit.Test

class ConversationAwarenessCoordinatorTest {
    @Test fun speakingAndStopPersistDuckAndRestore() {
        val c = ConversationAwarenessCoordinator(volumePercent = 50)
        val start = c.onStatus(1, 20, 100)
        assertTrue(start.contains(ConversationAwarenessAction.PersistBaseline(20)))
        assertTrue(start.contains(ConversationAwarenessAction.DuckTo(10)))
        assertTrue(start.contains(ConversationAwarenessAction.ScheduleTimeout))
        val stop = c.onStatus(0, 10, 200)
        assertTrue(stop.contains(ConversationAwarenessAction.RestoreTo(20)))
        assertTrue(stop.contains(ConversationAwarenessAction.ClearBaseline))
        assertFalse(c.isActive)
    }
    @Test fun repeatedSpeechPreservesBaseline() {
        val c = ConversationAwarenessCoordinator(volumePercent = 50)
        c.onStatus(1, 20, 1)
        assertFalse(c.onStatus(2, 10, 2).any { it is ConversationAwarenessAction.PersistBaseline })
        assertTrue(c.onStatus(0, 10, 3).contains(ConversationAwarenessAction.RestoreTo(20)))
    }
    @Test fun manualEndLatchesUntilSpeechStops() {
        val c = ConversationAwarenessCoordinator(volumePercent = 50)
        c.onStatus(1, 20, 1)
        assertTrue(c.endManually(10).contains(ConversationAwarenessAction.RestoreTo(20)))
        assertTrue(c.isManualEndLatched)
        assertFalse(c.onStatus(1, 20, 2).any { it is ConversationAwarenessAction.DuckTo })
        c.onStatus(0, 20, 3)
        assertFalse(c.isManualEndLatched)
        assertTrue(c.onStatus(1, 20, 4).contains(ConversationAwarenessAction.DuckTo(10)))
    }
    @Test fun timeoutRestoresAndEarlyWakeReschedules() {
        val c = ConversationAwarenessCoordinator(volumePercent = 50, timeoutMs = 100)
        c.onStatus(1, 20, 10)
        assertEquals(listOf(ConversationAwarenessAction.ScheduleTimeout), c.onTimeout(10, 109))
        val actions = c.onTimeout(10, 110)
        assertTrue(actions.contains(ConversationAwarenessAction.RestoreTo(20)))
        assertTrue(actions.contains(ConversationAwarenessAction.ClearBaseline))
    }
    @Test fun configurationChangeRetainsBaselineAndUsesActualMaximum() {
        val c = ConversationAwarenessCoordinator(volumePercent = 50)
        c.onStatus(1, 20, 1)
        c.updateConfig(20, false, false)
        assertTrue(c.onStatus(1, 10, 2, 40).contains(ConversationAwarenessAction.DuckTo(8)))
        assertTrue(c.onStatus(0, 8, 3).contains(ConversationAwarenessAction.RestoreTo(20)))
    }
}
