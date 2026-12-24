package me.kavishdevar.librepods.presentation.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class HearingTestTextTest {
    @Test fun preservesFocusedInput() {
        assertEquals("15.", hearingTestTextAfterEcho("15.", 10f, true))
    }
    @Test fun preservesNumericallyEquivalentInput() {
        assertEquals("15.", hearingTestTextAfterEcho("15.", 15f, false))
    }
    @Test fun updatesDifferentUnfocusedInput() {
        assertEquals("12.0", hearingTestTextAfterEcho("15", 12f, false))
    }
}
