package me.kavishdevar.librepods.presentation.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class EqualizerOffsetTest {
    private val maxOffset = 300f

    @Test
    fun endpointsMapBetweenOffsetAndEqValue() {
        assertEquals(100, offsetToEqValue(-maxOffset, maxOffset))
        assertEquals(0, offsetToEqValue(maxOffset, maxOffset))
        assertEquals(-maxOffset, eqValueToOffset(100, maxOffset), 0.001f)
        assertEquals(maxOffset, eqValueToOffset(0, maxOffset), 0.001f)
    }

    @Test
    fun roundTripKeepsValuesStableWithinTolerance() {
        for (value in 0..100) {
            val offset = eqValueToOffset(value, maxOffset)
            assertEquals(value, offsetToEqValue(offset, maxOffset))
        }
    }

    @Test
    fun valuesAreClampedToValidRange() {
        assertEquals(100, offsetToEqValue(-maxOffset * 3f, maxOffset))
        assertEquals(0, offsetToEqValue(maxOffset * 3f, maxOffset))
        assertEquals(100, offsetToEqValue(-maxOffset, maxOffset))
        assertEquals(0, offsetToEqValue(maxOffset, maxOffset))
    }
}
