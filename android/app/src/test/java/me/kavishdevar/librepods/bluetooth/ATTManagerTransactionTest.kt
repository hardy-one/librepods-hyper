package me.kavishdevar.librepods.bluetooth

import android.bluetooth.BluetoothSocket
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import sun.misc.Unsafe

class ATTManagerTransactionTest {
    private fun socket(): BluetoothSocket {
        val f = Unsafe::class.java.getDeclaredField("theUnsafe")
        f.isAccessible = true
        return (f.get(null) as Unsafe).allocateInstance(BluetoothSocket::class.java) as BluetoothSocket
    }
    @Test fun errorPduWakesReadWithoutWaitingForTimeout() {
        val m = ATTManagerv2 { socket() }
        m.outputProviderForTesting = { object : OutputStream() {
            override fun write(b: Int) {}
            override fun write(b: ByteArray) { m.dispatchIncomingPdu(byteArrayOf(1, 0x0a, 0, 0, 1)) }
        } }
        val start = System.nanoTime()
        assertNull(m.readCharacteristic(ATTHandles.entries.first(), 2000))
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 1000)
    }
    @Test fun staleResponseIsClearedBeforeRequest() {
        val m = ATTManagerv2 { socket() }
        m.dispatchIncomingPdu(byteArrayOf(0x0b, 99))
        m.outputProviderForTesting = { object : OutputStream() {
            override fun write(b: Int) {}
            override fun write(b: ByteArray) { m.dispatchIncomingPdu(byteArrayOf(0x0b, 42)) }
        } }
        assertArrayEquals(byteArrayOf(42), m.readCharacteristic(ATTHandles.entries.first(), 100))
    }
    @Test fun writeErrorDoesNotUpdateCache() {
        val m = ATTManagerv2 { socket() }
        val handle = ATTHandles.entries.first()
        m.characteristicList[handle] = byteArrayOf(7)
        m.outputProviderForTesting = { object : OutputStream() {
            override fun write(b: Int) {}
            override fun write(b: ByteArray) { m.dispatchIncomingPdu(byteArrayOf(1, 0x12, 0, 0, 1)) }
        } }
        m.writeCharacteristic(handle, byteArrayOf(8), 100)
        assertArrayEquals(byteArrayOf(7), m.characteristicList[handle])
    }
    @Test fun requestsWaitForPreviousResponse() {
        val m = ATTManagerv2 { socket() }
        val wroteFirst = CountDownLatch(1)
        val wroteSecond = CountDownLatch(1)
        var count = 0
        m.outputProviderForTesting = { object : OutputStream() {
            override fun write(b: Int) {}
            override fun write(b: ByteArray) { if (++count == 1) wroteFirst.countDown() else wroteSecond.countDown() }
        } }
        val first = Thread { m.readCharacteristic(ATTHandles.entries.first(), 2000) }
        val second = Thread { m.readCharacteristic(ATTHandles.entries.first(), 2000) }
        first.start(); assertTrue(wroteFirst.await(1, TimeUnit.SECONDS)); second.start()
        assertFalse(wroteSecond.await(100, TimeUnit.MILLISECONDS))
        m.dispatchIncomingPdu(byteArrayOf(0x0b, 1))
        assertTrue(wroteSecond.await(1, TimeUnit.SECONDS))
        m.dispatchIncomingPdu(byteArrayOf(0x0b, 2))
        first.join(1000); second.join(1000)
        assertFalse(first.isAlive); assertFalse(second.isAlive)
    }
}
