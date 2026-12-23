package me.kavishdevar.librepods.bluetooth

import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.ControlCommandIdentifiers
import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.Opcodes
import me.kavishdevar.librepods.data.AirPodsNotifications
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CountDownLatch

class AACPManagerProtocolHardeningTest {
    private class TestTransport(
        private var connected: Boolean = true,
        private val failOnWrite: Boolean = false
    ) : AACPManager.SocketTransport {
        val written = ByteArrayOutputStream()
        override val isConnected: Boolean get() = connected
        override val outputStream: OutputStream = object : OutputStream() {
            override fun write(byte: Int) {
                if (failOnWrite) throw IOException("simulated write failure")
                written.write(byte)
            }

            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                if (failOnWrite) throw IOException("simulated write failure")
                written.write(bytes, offset, length)
            }
        }
        fun disconnect() { connected = false }
    }

    private fun packet(vararg bytes: Int): ByteArray =
        byteArrayOf(4, 0, 4, 0) + bytes.map { it.toByte() }.toByteArray()

    @Test fun disconnectedKeepsControlCommandListenersAndNotifiesAfterReconnect() {
        val manager = AACPManager()
        val observed = mutableListOf<Int>()
        val listener = object : AACPManager.ControlCommandListener {
            override fun onControlCommandReceived(command: AACPManager.ControlCommand) {
                observed += command.value[0].toInt()
            }
        }
        manager.registerControlCommandListener(ControlCommandIdentifiers.LISTENING_MODE, listener)

        manager.disconnected()
        assertEquals(listOf<Int>(), observed)

        val notification = packet(
            Opcodes.CONTROL_COMMAND.toInt(), 0,
            ControlCommandIdentifiers.LISTENING_MODE.value.toInt(), 3, 0, 0, 0
        )
        manager.receivePacket(notification)
        assertEquals(listOf(3), observed)
        assertEquals(3, manager.getControlCommandStatus(ControlCommandIdentifiers.LISTENING_MODE)!!.value[0].toInt())
    }

    @Test fun malformedShortPacketsDoNotDropLaterValidPacketsInSameBatch() {
        val manager = AACPManager()
        val seen = mutableListOf<String>()
        val earDetection = AirPodsNotifications.EarDetection()
        val conversationAwareness = AirPodsNotifications.ConversationAwarenessNotification()
        manager.setPacketCallback(Proxy.newProxyInstance(
            AACPManager.PacketCallback::class.java.classLoader,
            arrayOf(AACPManager.PacketCallback::class.java)
        ) { _, method, args ->
            when (method.name) {
                "onStemPressReceived" -> seen += "stem"
                "onEarDetectionReceived" -> {
                    val data = args[0] as ByteArray
                    if (earDetection.isEarDetectionNotification(data)) {
                        earDetection.setStatus(data)
                        seen += "ear:${earDetection.status.joinToString("/")}"
                    }
                }
                "onConversationAwarenessReceived" -> {
                    val data = args[0] as ByteArray
                    if (conversationAwareness.isConversationAwarenessNotification(data)) {
                        conversationAwareness.setData(data)
                        seen += "ca:${conversationAwareness.status}"
                    }
                }
                "onControlCommandReceived" -> seen += "control"
            }
            null
        } as AACPManager.PacketCallback)

        val shortEar = packet(Opcodes.EAR_DETECTION.toInt(), 0, 0)
        val validStem = packet(Opcodes.STEM_PRESS.toInt(), 0, 0, 0, 0, 0, 5, 1)
        val shortCa = packet(Opcodes.CONVERSATION_AWARENESS.toInt(), 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        val validEar = byteArrayOf(4, 0, 4, 0, 6, 0, 1, 0, 0, 0)
        val validCa = byteArrayOf(4, 0, 4, 0, 0x4B, 0, 2, 0, 0, 7)
        val validControl = packet(Opcodes.CONTROL_COMMAND.toInt(), 0, ControlCommandIdentifiers.LISTENING_MODE.value.toInt(), 2, 0, 0, 0)
        assertTrue(earDetection.isEarDetectionNotification(validEar))
        assertTrue(conversationAwareness.isConversationAwarenessNotification(validCa))

        assertFalse(earDetection.isEarDetectionNotification(shortEar))
        assertFalse(conversationAwareness.isConversationAwarenessNotification(shortCa.copyOf(9)))
        earDetection.setStatus(shortEar)
        conversationAwareness.setData(shortCa)
        assertEquals(listOf(0x00.toByte(), 0x00.toByte()), earDetection.status)
        assertEquals(0.toByte(), conversationAwareness.status)

        manager.receivePacket(validStem)
        manager.receivePacket(validEar)
        manager.receivePacket(validCa)
        manager.receivePacket(validControl)
        assertEquals(listOf("stem", "ear:1/0", "ca:7", "control"), seen)

        manager.receivePacket(shortEar)
        manager.receivePacket(shortCa.copyOf(9))
        assertEquals(listOf("stem", "ear:1/0", "ca:7", "control"), seen)
    }

    @Test fun sendControlCommandWritesStatusOnlyOnceWhenTransmissionSucceeds() {
        val manager = AACPManager()
        val transport = TestTransport()
        assertTrue(manager.sendPacketToTransport(
            manager.createDataPacket(manager.createControlCommandPacket(ControlCommandIdentifiers.LISTENING_MODE.value, byteArrayOf(4))),
            transport,
            commandIdentifier = ControlCommandIdentifiers.LISTENING_MODE.value,
            commandValue = byteArrayOf(4)
        ))
        assertEquals(11, transport.written.size())
        run {
            val observed = mutableListOf<Int>()
            manager.registerControlCommandListener(ControlCommandIdentifiers.LISTENING_MODE,
                object : AACPManager.ControlCommandListener {
                    override fun onControlCommandReceived(command: AACPManager.ControlCommand) {
                        observed += command.value[0].toInt()
                    }
                })
            assertTrue(manager.sendPacketToTransport(
                manager.createDataPacket(manager.createControlCommandPacket(ControlCommandIdentifiers.LISTENING_MODE.value, byteArrayOf(4))),
                transport,
                commandIdentifier = ControlCommandIdentifiers.LISTENING_MODE.value,
                commandValue = byteArrayOf(4)
            ))
            assertEquals(listOf(4), observed)
            assertEquals(4, manager.getControlCommandStatus(ControlCommandIdentifiers.LISTENING_MODE)!!.value[0].toInt())
            assertEquals(1, manager.getControlCommandStatusSnapshot().count { it.identifier == ControlCommandIdentifiers.LISTENING_MODE })
        }
    }

    @Test fun sendControlCommandDoesNotWriteStatusWhenSocketIsUnavailableOrMismatched() {
        val manager = AACPManager()
        val observed = mutableListOf<Int>()
        manager.registerControlCommandListener(ControlCommandIdentifiers.LISTENING_MODE,
            object : AACPManager.ControlCommandListener {
                override fun onControlCommandReceived(command: AACPManager.ControlCommand) {
                    observed += command.value[0].toInt()
                }
            })
        val controlPacket = manager.createDataPacket(
            manager.createControlCommandPacket(ControlCommandIdentifiers.LISTENING_MODE.value, byteArrayOf(3))
        )

        assertFalse(manager.sendPacketToTransport(controlPacket, null, ControlCommandIdentifiers.LISTENING_MODE.value, byteArrayOf(3)))
        assertEquals(listOf<Int>(), observed)
        assertNull(manager.getControlCommandStatus(ControlCommandIdentifiers.LISTENING_MODE))

        val disconnected = TestTransport().also { it.disconnect() }
        assertFalse(manager.sendPacketToTransport(controlPacket, disconnected, ControlCommandIdentifiers.LISTENING_MODE.value, byteArrayOf(3)))
        assertEquals(listOf<Int>(), observed)
        assertNull(manager.getControlCommandStatus(ControlCommandIdentifiers.LISTENING_MODE))

        val failing = TestTransport(failOnWrite = true)
        assertFalse(manager.sendPacketToTransport(controlPacket, failing, ControlCommandIdentifiers.LISTENING_MODE.value, byteArrayOf(3)))
        assertEquals(listOf<Int>(), observed)
        assertNull(manager.getControlCommandStatus(ControlCommandIdentifiers.LISTENING_MODE))

        // No socket bound at all: sendControlCommand must not record a "sent" status.
        assertFalse(manager.sendControlCommand(ControlCommandIdentifiers.LISTENING_MODE.value, 3))
        assertEquals(listOf<Int>(), observed)
        assertNull(manager.getControlCommandStatus(ControlCommandIdentifiers.LISTENING_MODE))
    }

    @Test fun informationPacketWithEmptyBodyDoesNotThrow() {
        val manager = AACPManager()
        val information = manager.parseInformationPacket(packet(Opcodes.INFORMATION.toInt(), 0))
        assertEquals("", information.name)
        assertEquals("", information.version3)
    }

    @Test fun statusReadersAreThreadSafeDuringConcurrentControlCommandUpdates() {
        val manager = AACPManager()
        val transport = TestTransport()
        val controlPacket = manager.createDataPacket(
            manager.createControlCommandPacket(ControlCommandIdentifiers.LISTENING_MODE.value, byteArrayOf(1))
        )
        val start = CountDownLatch(1)
        val writer = Thread {
            start.await()
            repeat(200) {
                manager.sendPacketToTransport(
                    controlPacket,
                    transport,
                    ControlCommandIdentifiers.LISTENING_MODE.value,
                    byteArrayOf((it % 4 + 1).toByte())
                )
                manager.disconnected()
            }
        }
        val readers = (0 until 3).map {
            Thread {
                start.await()
                repeat(400) {
                    manager.getControlCommandStatusSnapshot()
                    manager.getControlCommandStatus(ControlCommandIdentifiers.LISTENING_MODE)
                }
            }
        }
        writer.start()
        readers.forEach { it.start() }
        start.countDown()
        writer.join(10_000)
        readers.forEach { it.join(10_000) }
        assertFalse(writer.isAlive)
        assertTrue(readers.none { it.isAlive })
    }
}
