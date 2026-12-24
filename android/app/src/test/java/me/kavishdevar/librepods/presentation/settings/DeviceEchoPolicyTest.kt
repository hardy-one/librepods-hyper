package me.kavishdevar.librepods.presentation.settings

import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.ControlCommandIdentifiers as Id
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceEchoPolicyTest {
    @Test fun matchingEchoIsIgnored() {
        assertEquals(DeviceEchoPolicy.Decision.Ignore, DeviceEchoPolicy.decide(4, 4, 100L, 200L))
    }
    @Test fun differentEchoWaitsForRemainingGrace() {
        assertEquals(DeviceEchoPolicy.Decision.ApplyAfter(1100), DeviceEchoPolicy.decide(5, 4, 100L, 500L))
    }
    @Test fun expiredGraceAppliesImmediately() {
        assertEquals(DeviceEchoPolicy.Decision.ApplyAfter(0), DeviceEchoPolicy.decide(5, 4, 100L, 1600L))
    }
    @Test fun initialValueAppliesImmediately() {
        assertEquals(DeviceEchoPolicy.Decision.ApplyAfter(0), DeviceEchoPolicy.decide(5, null, null, 100L))
    }
    @Test fun newEditInvalidatesDelayedValue() {
        assertFalse(DeviceEchoPolicy.canApply(7, 8))
        assertTrue(DeviceEchoPolicy.canApply(7, 7))
    }
    @Test fun clockMovingBackDoesNotExtendGrace() {
        assertEquals(DeviceEchoPolicy.Decision.ApplyAfter(1500), DeviceEchoPolicy.decide(5, 4, 200L, 100L))
    }
    @Test fun bothHearingAidFlagsMustBeEnabled() {
        val states = mapOf(Id.HEARING_AID to byteArrayOf(1, 1), Id.HEARING_ASSIST_CONFIG to byteArrayOf(1))
        assertTrue(isHearingAidEnabled(states))
        assertFalse(isHearingAidEnabled(states + (Id.HEARING_AID to byteArrayOf(1, 2))))
        assertFalse(isHearingAidEnabled(states + (Id.HEARING_ASSIST_CONFIG to byteArrayOf(2))))
        assertFalse(isHearingAidEnabled(emptyMap()))
    }
    @Test fun formatsSdkVersionsWithoutAndroidRuntime() {
        assertEquals("BuildX (SDK 35)", formatSystemVersionText(35, null, "BuildX"))
        assertEquals("BuildX (SDK 35)", formatSystemVersionText(35, 3600001, "BuildX"))
        assertEquals("BuildX (SDK 3600001)", formatSystemVersionText(36, 3600001, "BuildX"))
        assertEquals("BuildX (SDK 36)", formatSystemVersionText(36, 1, "BuildX"))
    }
}
