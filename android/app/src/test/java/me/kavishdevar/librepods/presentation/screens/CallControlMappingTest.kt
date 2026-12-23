package me.kavishdevar.librepods.presentation.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallControlMappingTest {
    @Test
    fun selectedSinglePressActionTracksFlippedState() {
        // byte[1] == 0x03 (flipped=false): mute/unmute takes single press, hang up double press.
        assertTrue(isSinglePressAction(actionIsMuteUnmute = true, flipped = false))
        assertFalse(isSinglePressAction(actionIsMuteUnmute = false, flipped = false))

        // byte[1] == 0x02 (flipped=true): mute/unmute takes double press, hang up single press.
        assertFalse(isSinglePressAction(actionIsMuteUnmute = true, flipped = true))
        assertTrue(isSinglePressAction(actionIsMuteUnmute = false, flipped = true))
    }

    @Test
    fun tappingPressOnceAssignsSinglePressToEditedAction() {
        // mute/unmute = press once => callback false => bytes 0x03.
        assertFalse(callControlFlippedValue(actionIsMuteUnmute = true, selectedIsPressOnce = true))
        // hang up = press once => mute/unmute = press twice => callback true => bytes 0x02.
        assertTrue(callControlFlippedValue(actionIsMuteUnmute = false, selectedIsPressOnce = true))
    }

    @Test
    fun tappingPressTwiceAssignsDoublePressToEditedAction() {
        // mute/unmute = press twice => callback true => bytes 0x02.
        assertTrue(callControlFlippedValue(actionIsMuteUnmute = true, selectedIsPressOnce = false))
        // hang up = press twice => mute/unmute = press once => callback false => bytes 0x03.
        assertFalse(callControlFlippedValue(actionIsMuteUnmute = false, selectedIsPressOnce = false))
    }

    @Test
    fun callbackValueIsStableAcrossRepeatedTaps() {
        // Clicking the same item twice must send the same semantic value regardless of echo state.
        repeat(2) {
            assertFalse(callControlFlippedValue(actionIsMuteUnmute = true, selectedIsPressOnce = true))
            assertTrue(callControlFlippedValue(actionIsMuteUnmute = true, selectedIsPressOnce = false))
        }
    }
}
