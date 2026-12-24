package me.kavishdevar.librepods.utils

import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.StemPressType
import me.kavishdevar.librepods.data.StemAction
import org.junit.Assert.*
import org.junit.Test

class R3ServicePolicyTest {
    @Test fun nativeSinglePressIsNotDuplicated() {
        assertFalse(StemActionPolicy.shouldHandlePlayPauseLocally(StemPressType.SINGLE_PRESS, StemAction.PLAY_PAUSE))
        assertTrue(StemActionPolicy.shouldHandlePlayPauseLocally(StemPressType.DOUBLE_PRESS, StemAction.PLAY_PAUSE))
        assertTrue(StemActionPolicy.shouldHandlePlayPauseLocally(StemPressType.TRIPLE_PRESS, StemAction.PLAY_PAUSE))
        assertTrue(StemActionPolicy.shouldHandlePlayPauseLocally(StemPressType.LONG_PRESS, StemAction.PLAY_PAUSE))
        assertTrue(StemActionPolicy.shouldHandlePlayPauseLocally(StemPressType.SINGLE_PRESS, StemAction.NEXT_TRACK))
    }
    @Test fun widgetRequiresSameMacAndFreshRequest() {
        val request = WidgetAncRequest.Pending(2, "AA:BB", 1000)
        assertTrue(WidgetAncRequest.isDeliverable(request, "aa:bb", 31000))
        assertFalse(WidgetAncRequest.isDeliverable(request, "AA:BB", 31001))
        assertFalse(WidgetAncRequest.isDeliverable(request, "CC:DD", 1100))
        assertFalse(WidgetAncRequest.isDeliverable(request, null, 1100))
        assertFalse(WidgetAncRequest.isDeliverable(WidgetAncRequest.Pending(2, null, 1000), "AA:BB", 1100))
    }
    @Test fun reportedOffSettingOverridesLocalDefault() {
        assertFalse(WidgetAncRequest.shouldAllowOffMode(byteArrayOf(0), true))
        assertTrue(WidgetAncRequest.shouldAllowOffMode(byteArrayOf(1), false))
        assertTrue(WidgetAncRequest.shouldAllowOffMode(null, true))
    }
    @Test fun renameCompensationIsBoundedPerSession() {
        val tracker = RenameSendTracker()
        assertTrue(tracker.shouldSendCompensation("AA", "New", "Old"))
        assertFalse(tracker.shouldSendCompensation("AA", "New", "Old"))
        tracker.clearSession("AA")
        assertTrue(tracker.shouldSendCompensation("AA", "New", "Old"))
        assertFalse(tracker.shouldSendCompensation("AA", "New", "New"))
        assertFalse(tracker.shouldSendCompensation("AA", "New", "Old"))
    }
    @Test fun reportedOldOrBlankNameCannotReplaceTarget() {
        assertEquals("New", RenameReconciliation.displayName("Old", "New", "New"))
        assertEquals("New", RenameReconciliation.displayName("", "New", "New"))
        assertEquals("Existing", RenameReconciliation.displayName(" ", null, "Existing"))
        assertEquals("Reported", RenameReconciliation.displayName("Reported", null, "Existing"))
    }
    @Test fun newRenameCanBeSentAfterAnEarlierSubmission() {
        val tracker = RenameSendTracker()
        tracker.markSent("AA", "New")
        tracker.onUserSubmitted("AA", "New")
        assertTrue(tracker.shouldSend("AA", "New"))
        assertFalse(tracker.shouldSendCompensation("AA", "New", "New"))
    }
    @Test fun explicitLocalAndPendingValuesPreserveFalse() {
        assertNull(XposedRemotePrefSync.selectLocalBoolean(null, null))
        assertEquals(false, XposedRemotePrefSync.selectLocalBoolean(false, null))
        assertEquals(true, XposedRemotePrefSync.selectLocalBoolean(false, true))
        assertEquals(false, XposedRemotePrefSync.selectLocalBoolean(true, false))
    }
    @Test fun onlinePutAlwaysUsesNewestValue() {
        val result = me.kavishdevar.librepods.data.XposedRemotePrefImpl.planPut(null, true, "vendor_id_hook", true)
        assertTrue(result.shouldWriteRemote)
        assertTrue(result.value)
        assertFalse(result.shouldPersistPending)
    }
}
