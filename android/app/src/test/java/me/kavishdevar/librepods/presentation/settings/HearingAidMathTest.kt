package me.kavishdevar.librepods.presentation.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HearingAidMathTest {
    private val tolerance = 1e-5f

    @Test
    fun splitMatchesAverageAndRightMinusLeft() {
        val controls = splitEarAmplifications(0.2f, 0.8f)
        assertEquals(0.5f, controls.netAmplification, tolerance)
        assertEquals(0.6f, controls.balance, tolerance)
    }

    @Test
    fun combineRestoresLeftAndRightFromExampleValues() {
        val amps = combineEarAmplifications(0.5f, 0.6f)
        assertEquals(0.2f, amps.left, tolerance)
        assertEquals(0.8f, amps.right, tolerance)
    }

    @Test
    fun exampleRoundTripIsLossless() {
        val left = 0.2f
        val right = 0.8f
        val controls = splitEarAmplifications(left, right)
        val restored = combineEarAmplifications(
            controls.netAmplification,
            controls.balance,
        )
        assertEquals(left, restored.left, tolerance)
        assertEquals(right, restored.right, tolerance)
    }

    @Test
    fun negativeBalanceCombinesInCorrectDirection() {
        val amps = combineEarAmplifications(0f, -1f)
        assertEquals(0.5f, amps.left, tolerance)
        assertEquals(-0.5f, amps.right, tolerance)
    }

    @Test
    fun losslessRoundTripAcrossWideRange() {
        val samples = listOf(
            0.2f to 0.8f,
            -0.4f to 0.3f,
            -0.75f to -0.25f,
            0.1f to -0.6f,
        )
        samples.forEach { (left, right) ->
            val controls = splitEarAmplifications(left, right)
            val restored = combineEarAmplifications(controls.netAmplification, controls.balance)
            assertEquals(left, restored.left, tolerance)
            assertEquals(right, restored.right, tolerance)
        }
    }

    @Test
    fun editingLeftToneDoesNotOverwriteRightTone() {
        val original = EarToneSettings(
            leftTone = 0.2f,
            rightTone = 0.9f,
            leftConversationBoost = false,
            rightConversationBoost = true,
            leftAmbientNoiseReduction = 0.1f,
            rightAmbientNoiseReduction = 0.7f,
        )
        val edited = original.withLeftTone(-0.4f)
        assertEquals(-0.4f, edited.leftTone, tolerance)
        assertEquals(0.9f, edited.rightTone, tolerance)
        assertEquals(0.7f, edited.rightAmbientNoiseReduction, tolerance)
        assertTrue(edited.rightConversationBoost)
    }

    @Test
    fun editingLeftBoostDoesNotOverwriteRightBoost() {
        val original = EarToneSettings(0.2f, 0.9f, false, true, 0.1f, 0.7f)
        val edited = original.withLeftConversationBoost(true)
        assertTrue(edited.leftConversationBoost)
        assertTrue(edited.rightConversationBoost)
        assertEquals(0.2f, edited.leftTone, tolerance)
        assertEquals(0.9f, edited.rightTone, tolerance)
    }

    @Test
    fun editingLeftAmbientDoesNotOverwriteRightAmbient() {
        val original = EarToneSettings(0.2f, 0.9f, false, true, 0.1f, 0.7f)
        val edited = original.withLeftAmbientNoiseReduction(0.55f)
        assertEquals(0.55f, edited.leftAmbientNoiseReduction, tolerance)
        assertEquals(0.7f, edited.rightAmbientNoiseReduction, tolerance)
        assertEquals(0.9f, edited.rightTone, tolerance)
    }

    @Test
    fun editingRightChannelLeavesLeftUntouched() {
        val original = EarToneSettings(0.2f, 0.9f, true, false, 0.1f, 0.7f)
        val edited = original
            .withRightTone(0.33f)
            .withRightConversationBoost(true)
            .withRightAmbientNoiseReduction(0.25f)
        assertEquals(0.2f, edited.leftTone, tolerance)
        assertEquals(0.1f, edited.leftAmbientNoiseReduction, tolerance)
        assertTrue(edited.leftConversationBoost)
        assertFalse(edited.rightConversationBoost.not())
        assertEquals(0.33f, edited.rightTone, tolerance)
        assertEquals(0.25f, edited.rightAmbientNoiseReduction, tolerance)
    }

    @Test
    fun unchangedEarSettingsRemainIdenticalThroughCopies() {
        val original = EarToneSettings(0.2f, 0.9f, true, false, 0.1f, 0.7f)
        val copy = original.withLeftTone(original.leftTone)
        assertEquals(original, copy)
    }
}
