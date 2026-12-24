package me.kavishdevar.librepods.bluetooth

import me.kavishdevar.librepods.data.parseTransparencySettingsResponse
import me.kavishdevar.librepods.data.AirPodsNotifications
import sun.misc.Unsafe
import org.junit.Assert.*
import org.junit.Test

class ProtocolBoundaryTest {
    @Test fun transparencyRequiresExactlyOneHundredBytes() {
        for (n in 0..99) assertNull(parseTransparencySettingsResponse(ByteArray(n)))
        assertNotNull(parseTransparencySettingsResponse(ByteArray(100)))
        assertNull(parseTransparencySettingsResponse(ByteArray(100))!!.ownVoiceAmplification)
        assertNotNull(parseTransparencySettingsResponse(ByteArray(104))!!.ownVoiceAmplification)
    }
    @Test fun heartbeatRejectsNegative64BitLength() {
        val protocol = AirPodsHeartRateProtocol()
        val method = protocol.javaClass.getDeclaredMethod("parseMessage", ByteArray::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        method.isAccessible = true
        val data = byteArrayOf(0x0a) + ByteArray(9) { 0xff.toByte() } + byteArrayOf(0x01)
        assertNull(method.invoke(protocol, data, 0, data.size))
    }
    @Test fun statusComparisonIgnoresTimestampButNotBattery() {
        val first = BLEManager.AirPodsStatus(address = "A", leftBattery = 10, lastSeen = 1)
        assertTrue(first.hasSameSemanticsAs(first.copy(lastSeen = 2)))
        assertFalse(first.hasSameSemanticsAs(first.copy(leftBattery = 11)))
    }
    @Test fun ancNameTracksStatus() {
        val anc = AirPodsNotifications.ANC()
        anc.setStatus(byteArrayOf(3))
        assertEquals("TRANSPARENCY", anc.name)
        anc.setStatus(byteArrayOf(4))
        assertEquals("ADAPTIVE", anc.name)
    }
    @Test fun shortBatteryPacketUsesUnsignedValues() {
        val battery = AirPodsNotifications.BatteryNotification()
        val packet = ByteArray(16)
        packet[7] = 4; packet[9] = 0xff.toByte(); packet[10] = 2
        packet[12] = 2; packet[14] = 75; packet[15] = 2
        battery.setBattery(packet)
        assertEquals(255, battery.getBattery()[0].level)
        assertEquals(75, battery.getBattery()[1].level)
    }
    @Test fun bleBatteryRejectsSentinelsAndInvalidLevels() {
        val f = Unsafe::class.java.getDeclaredField("theUnsafe"); f.isAccessible = true
        val manager = (f.get(null) as Unsafe).allocateInstance(BLEManager::class.java)
        val method = BLEManager::class.java.getDeclaredMethod("formatBattery", Int::class.javaPrimitiveType)
        method.isAccessible = true
        assertEquals(Pair(false, null), method.invoke(manager, 0x7f))
        assertEquals(Pair(true, null), method.invoke(manager, -1))
        assertEquals(Pair(false, null), method.invoke(manager, 101))
        assertEquals(Pair(true, 100), method.invoke(manager, 0xe4))
    }
}
