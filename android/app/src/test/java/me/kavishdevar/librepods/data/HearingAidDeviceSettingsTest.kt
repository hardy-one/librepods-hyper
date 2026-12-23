package me.kavishdevar.librepods.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class HearingAidDeviceSettingsTest {
    private val settings = HearingAidSettings(
        leftEQ = floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f),
        rightEQ = floatArrayOf(11f, 12f, 13f, 14f, 15f, 16f, 17f, 18f),
        leftAmplification = 0.25f,
        rightAmplification = 0.75f,
        leftTone = -0.5f,
        rightTone = 0.5f,
        leftConversationBoost = true,
        rightConversationBoost = false,
        leftAmbientNoiseReduction = 0.4f,
        rightAmbientNoiseReduction = 0.6f,
        netAmplification = 0.5f,
        balance = 0.5f,
        ownVoiceAmplification = 0.8f,
    )

    @Test
    fun echoIsAppliedImmediatelyAndAfterGraceFollowingEdits() {
        assertTrue(shouldApplyDeviceEcho(userEdited = false, lastEditAtMillis = 0L, nowMillis = 1_000L))
        assertFalse(
            shouldApplyDeviceEcho(
                userEdited = true,
                lastEditAtMillis = 1_000L,
                nowMillis = 1_500L,
                graceMillis = 1_500L,
            )
        )
        assertTrue(
            shouldApplyDeviceEcho(
                userEdited = true,
                lastEditAtMillis = 1_000L,
                nowMillis = 2_500L,
                graceMillis = 1_500L,
            )
        )
    }

    @Test
    fun hearingAidPacketWritesAllFieldsWithoutMutatingSource() {
        val source = ByteArray(104) { 0x11 }
        val original = source.copyOf()
        val packet = buildHearingAidSettingsPacket(source, settings)
        assertNotNull(packet)
        packet!!
        assertArrayEquals("source snapshot must not be mutated", original, source)

        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x64.toByte(), packet[2])
        assertEquals(1f, buffer.getFloat(4), 0f)
        assertEquals(8f, buffer.getFloat(4 + 7 * 4), 0f)
        assertEquals(0.25f, buffer.getFloat(36), 0f)
        assertEquals(-0.5f, buffer.getFloat(40), 0f)
        assertEquals(1f, buffer.getFloat(44), 0f)
        assertEquals(0.4f, buffer.getFloat(48), 0f)
        assertEquals(11f, buffer.getFloat(52), 0f)
        assertEquals(18f, buffer.getFloat(52 + 7 * 4), 0f)
        assertEquals(0.75f, buffer.getFloat(84), 0f)
        assertEquals(0.5f, buffer.getFloat(88), 0f)
        assertEquals(0f, buffer.getFloat(92), 0f)
        assertEquals(0.6f, buffer.getFloat(96), 0f)
        assertEquals(0.8f, buffer.getFloat(100), 0f)
    }

    @Test
    fun hearingAidPacketRejectsTooShortBaseData() {
        assertNull(buildHearingAidSettingsPacket(ByteArray(103), settings))
    }

    @Test
    fun transparencyPacketIncludesOwnVoiceOnlyWhenPresent() {
        val base = TransparencySettings(
            enabled = true,
            leftEQ = floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f),
            rightEQ = floatArrayOf(9f, 10f, 11f, 12f, 13f, 14f, 15f, 16f),
            leftAmplification = 0.2f,
            rightAmplification = 0.6f,
            leftTone = -0.3f,
            rightTone = 0.3f,
            leftConversationBoost = true,
            rightConversationBoost = false,
            leftAmbientNoiseReduction = 0.1f,
            rightAmbientNoiseReduction = 0.2f,
            netAmplification = 0.4f,
            balance = 0.4f,
            ownVoiceAmplification = null,
        )
        val withoutOwnVoice = buildTransparencySettingsPacket(base)
        assertEquals(100, withoutOwnVoice.size)

        val withOwnVoice = buildTransparencySettingsPacket(base.copy(ownVoiceAmplification = 0.9f))
        assertEquals(104, withOwnVoice.size)
        val buffer = ByteBuffer.wrap(withOwnVoice).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1f, buffer.getFloat(0), 0f)
        assertEquals(1f, buffer.getFloat(4), 0f)
        assertEquals(16f, buffer.getFloat(52 + 7 * 4), 0f)
        assertEquals(0.2f, buffer.getFloat(36), 0f)
        assertEquals(0.6f, buffer.getFloat(84), 0f)
        assertEquals(0.2f, buffer.getFloat(96), 0f)
        assertEquals(0.9f, buffer.getFloat(100), 0f)
    }

    @Test
    fun sendingNowReportsFailureForShortBaseData() {
        var sent = false
        val ok = sendHearingAidSettingsNow(ByteArray(10), settings) { _, _ -> sent = true }
        assertFalse(ok)
        assertFalse(sent)
    }
}
