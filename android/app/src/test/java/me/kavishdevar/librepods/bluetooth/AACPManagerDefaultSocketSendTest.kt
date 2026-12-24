package me.kavishdevar.librepods.bluetooth

import android.bluetooth.BluetoothSocket
import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.Opcodes
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import sun.misc.Unsafe

class AACPManagerDefaultSocketSendTest {
    private class FakeSocket(
        val output: ByteArrayOutputStream = ByteArrayOutputStream(),
        var connected: Boolean = true
    ) {
        val asBluetoothSocket: BluetoothSocket = run {
            val field = Unsafe::class.java.getDeclaredField("theUnsafe")
            field.isAccessible = true
            (field.get(null) as Unsafe).allocateInstance(BluetoothSocket::class.java) as BluetoothSocket
        }
        val transport = object : AACPManager.SocketTransport {
            override val isConnected: Boolean get() = connected
            override val outputStream get() = output
        }

        fun bytes(): ByteArray = output.toByteArray()
        fun clear() { output.reset() }
    }

    @After
    fun tearDown() {
        BluetoothConnectionManager.aacpSocket = null
    }

    private fun managerWith(fake: FakeSocket?): AACPManager =
        AACPManager().apply {
            socketProviderForTesting = { fake?.asBluetoothSocket }
            transportFactoryForTesting = { requireNotNull(fake).transport }
        }

    @Test
    fun sendDataPacketFallsBackToActiveSocketAndWritesFourByteHeader() {
        val fake = FakeSocket()
        val manager = managerWith(fake)
        val payload = byteArrayOf(Opcodes.RENAME, 0x00, 0x01, 0x03, 0x00, 0x41, 0x42, 0x43)

        assertTrue(manager.sendDataPacket(payload))
        assertArrayEquals(byteArrayOf(0x04, 0x00, 0x04, 0x00) + payload, fake.bytes())
    }

    @Test
    fun sendPacketWithoutExplicitSocketWritesBytes() {
        val fake = FakeSocket()
        val manager = managerWith(fake)
        val packet = byteArrayOf(4, 0, 4, 0, Opcodes.RENAME, 0)
        assertTrue(manager.sendPacket(packet))
        assertArrayEquals(packet, fake.bytes())
    }

    @Test
    fun sendPacketRejectsStaleSocketWithoutWritingToIt() {
        val active = FakeSocket()
        val stale = FakeSocket()
        val manager = managerWith(active)

        assertFalse(manager.sendPacket(byteArrayOf(0x04, 0, 0x04, 0, 0x09), expectedSocket = stale.asBluetoothSocket))
        assertEquals(0, active.bytes().size)
        assertEquals(0, stale.bytes().size)
    }

    @Test
    fun sendPacketReturnsFalseWhenNoSocketIsActive() {
        val manager = managerWith(null)
        assertFalse(manager.sendPacket(byteArrayOf(0x04, 0, 0x04, 0, 0x09)))
        assertFalse(manager.sendDataPacket(byteArrayOf(0x09, 0)))
    }

    @Test
    fun sendPacketAcceptsExplicitCurrentSocket() {
        val active = FakeSocket()
        val manager = managerWith(active)
        val packet = manager.createDataPacket(byteArrayOf(Opcodes.SET_FEATURE_FLAGS, 0x00, 0x01))

        assertTrue(manager.sendPacket(packet, expectedSocket = active.asBluetoothSocket))
        assertArrayEquals(packet, active.bytes())
    }

    @Test
    fun sendRenameUsesDefaultSocketWithHeaderAndOpcode() {
        val fake = FakeSocket()
        val manager = managerWith(fake)

        assertTrue(manager.sendRename("Buds"))
        assertArrayEquals(
            byteArrayOf(
                0x04, 0x00, 0x04, 0x00,
                Opcodes.RENAME, 0x00, 0x01, 0x04, 0x00,
                'B'.code.toByte(), 'u'.code.toByte(), 'd'.code.toByte(), 's'.code.toByte()
            ),
            fake.bytes()
        )
    }

    @Test
    fun sendPhoneMediaEQWritesMediaFirstAndOnlyUpdatesStateOnSuccess() {
        val fake = FakeSocket()
        val manager = managerWith(fake)
        val eq = FloatArray(8) { it.toFloat() }

        manager.sendPhoneMediaEQ(eq, phone = 0x01.toByte(), media = 0x02.toByte())
        val sent = fake.bytes()
        assertEquals(140, sent.size)
        assertEquals(Opcodes.HEADPHONE_ACCOMMODATION, sent[4])
        assertEquals(0x84.toByte(), sent[6])
        assertEquals(0x02.toByte(), sent[10]) // media
        assertEquals(0x01.toByte(), sent[11]) // phone
        assertTrue(manager.eqOnPhone)
        assertFalse(manager.eqOnMedia)
        assertArrayEquals(eq, manager.eqData, 0f)

        fake.clear()
        fake.connected = false
        manager.sendPhoneMediaEQ(FloatArray(8) { 0f }, phone = 0x02.toByte(), media = 0x01.toByte())
        assertTrue(manager.eqOnPhone)
        assertArrayEquals(eq, manager.eqData, 0f)
    }

    @Test
    fun explicitSocketIsCheckedAgainstGlobalSocketWhenNoTestProvider() {
        val active = FakeSocket()
        val stale = FakeSocket()
        BluetoothConnectionManager.aacpSocket = active.asBluetoothSocket
        val manager = AACPManager().apply { transportFactoryForTesting = { active.transport } }

        assertFalse(manager.sendDataPacket(byteArrayOf(0x09, 0), expectedSocket = stale.asBluetoothSocket))
        assertEquals(0, active.bytes().size)
        assertTrue(manager.sendDataPacket(byteArrayOf(Opcodes.RENAME, 0)))
        assertArrayEquals(byteArrayOf(0x04, 0, 0x04, 0, Opcodes.RENAME, 0), active.bytes())
    }
}
