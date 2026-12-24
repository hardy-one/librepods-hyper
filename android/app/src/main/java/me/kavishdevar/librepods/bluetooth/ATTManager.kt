/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods.bluetooth

import android.util.Log
import androidx.annotation.VisibleForTesting
import android.bluetooth.BluetoothSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "ATTManager"

enum class ATTHandles(val value: Int) {
    TRANSPARENCY(0x18),
    LOUD_SOUND_REDUCTION(0x1B),
    HEARING_AID(0x2A)
}

enum class ATTCCCDHandles(val value: Int) {
    TRANSPARENCY(ATTHandles.TRANSPARENCY.value + 1),
    //    LOUD_SOUND_REDUCTION(ATTHandles.LOUD_SOUND_REDUCTION.value + 1), // doesn't work
    HEARING_AID(ATTHandles.HEARING_AID.value + 1)
}

class ATTManagerv2() {
    val characteristicList = ConcurrentHashMap<ATTHandles, ByteArray>()

    @VisibleForTesting
    internal constructor(socketProvider: () -> BluetoothSocket?) : this() {
        this.socketProvider = socketProvider
    }

    private var socketProvider: () -> BluetoothSocket? = { BluetoothConnectionManager.attSocket }
    private fun activeSocket(): BluetoothSocket? = socketProvider()
    @VisibleForTesting internal var outputProviderForTesting: ((BluetoothSocket) -> java.io.OutputStream)? = null
    private fun outputFor(socket: BluetoothSocket) = outputProviderForTesting?.invoke(socket) ?: socket.outputStream

    internal companion object {
        const val MAX_RESPONSE_QUEUE_SIZE = 32
        const val ERROR_PDU_OPCODE: Byte = 0x01
    }

    private val responseQueues = ConcurrentHashMap<Byte, LinkedBlockingQueue<ByteArray>>()
    private val transactionLock = Any()

    private val readerRunning = AtomicBoolean(false)
    private val sessionGeneration = AtomicInteger(0)
    private val readerGeneration = AtomicInteger(0)
    private var readerThread: Thread? = null

    private var onNotificationReceived: ((handle: Byte, value: ByteArray) -> Unit)? = null

    @Synchronized
    fun startReader() {
        val previousThread = readerThread
        sessionGeneration.incrementAndGet()
        readerGeneration.incrementAndGet()
        readerRunning.set(false)
        previousThread?.interrupt()
        val socket = activeSocket() ?: return
        val generation = sessionGeneration.incrementAndGet()
        readerGeneration.set(generation)
        readerRunning.set(true)
        val thread = Thread {
            try {
                runReaderLoop(generation, socket)
            } catch (t: Throwable) {
                Log.e(TAG, "reader thread crashed: ${t.message}", t)
            } finally {
                if (readerGeneration.get() == generation) readerRunning.set(false)
                Log.d(TAG, "reader thread stopped")
            }
        }.also { it.name = "ATT-Reader"; it.isDaemon = true }
        readerThread = thread
        thread.start()
        Log.d(TAG, "reader started")
    }

    @Synchronized
    fun stopReader() {
        sessionGeneration.incrementAndGet()
        readerGeneration.incrementAndGet()
        readerRunning.set(false)
        readerThread?.interrupt()
        readerThread = null
    }

    fun setOnNotificationReceived(listener: ((handle: Byte, value: ByteArray) -> Unit)?) {
        onNotificationReceived = listener
    }

    fun enableNotification(handle: ATTCCCDHandles) {
        writeCharacteristic(handle.value.toByte(), byteArrayOf(0x01))
    }

    fun getCharacteristic(handle: ATTHandles): ByteArray? {
        val storedValue = characteristicList[handle]
        return if (storedValue?.isNotEmpty() != true) {
            readCharacteristic(handle)
        } else storedValue
    }

    fun readCharacteristic(handle: ATTHandles, timeoutMillis: Long = 2000): ByteArray? =
        synchronized(transactionLock) {
            val socket = activeSocket() ?: return@synchronized null
            responseQueues[0x0B]?.clear()
            try {
                val output = outputFor(socket)
                val pdu = byteArrayOf(0x0A, handle.value.toByte(), 0x00)
                synchronized(output) {
                    output.write(pdu)
                    output.flush()
                }
                Log.d(TAG, "sending read request: ${pdu.joinToString(" ") { String.format("%02X", it) }}")

                val resp = waitForResponse(0x0B, timeoutMillis) ?: run {
                    Log.e(TAG, "Timeout waiting for Read Response (0x0B) for handle ${handle.value}")
                    return@synchronized null
                }
                if (resp[0] == ERROR_PDU_OPCODE) {
                    Log.e(TAG, "ATT error response for read handle ${handle.value}")
                    return@synchronized null
                }

                Log.d(TAG, "read response: ${resp.joinToString(" ") { String.format("%02X", it) }}")
                val value = resp.copyOfRange(1, resp.size)
                characteristicList[handle] = value
                value
            } catch (e: Exception) {
                Log.e(TAG, "error reading characteristic: ${e.message}")
                null
            }
        }

    fun writeCharacteristic(handle: ATTHandles, data: ByteArray, timeoutMillis: Long = 2000) {
        if (writeCharacteristic(handle.value.toByte(), data, timeoutMillis)) {
            characteristicList[handle] = data
        }
    }

    fun writeCharacteristic(handle: Byte, data: ByteArray, timeoutMillis: Long = 2000): Boolean =
        synchronized(transactionLock) {
            val socket = activeSocket() ?: return@synchronized false
            responseQueues[0x13]?.clear()
            try {
                val output = outputFor(socket)
                val pdu = byteArrayOf(0x12, handle, 0x00) + data // 0x00 for LE
                synchronized(output) {
                    output.write(pdu)
                    output.flush()
                }
                Log.d(TAG, "sending write request: ${pdu.joinToString(" ") { String.format("%02X", it) }}")

                val resp = waitForResponse(0x13, timeoutMillis) ?: run {
                    Log.e(TAG, "timeout waiting for response (0x13) for handle ${String.format("%02X", handle)}")
                    return@synchronized false
                }
                if (resp[0] == ERROR_PDU_OPCODE) {
                    Log.e(TAG, "ATT error response for write handle ${String.format("%02X", handle)}")
                    return@synchronized false
                }
                Log.d(TAG, "write respose: ${resp.joinToString(" ") { String.format("%02X", it) }}")
                true
            } catch (e: Exception) {
                Log.e(TAG, "error writing characteristic: ${e.message}")
                false
            }
        }

    fun disconnected() {
        characteristicList.clear()
        stopReader()
        responseQueues.values.forEach { it.clear() }
        val socket = activeSocket() ?: return
        BluetoothConnectionManager.attSocket = null
        try {
            socket.close()
        } catch (e: Exception) {
            Log.w(TAG, "error closing socket: ${e.message}")
        }
        Log.d(TAG, "ATT disconnected")
    }

    @VisibleForTesting
    internal fun dispatchIncomingPdu(data: ByteArray) {
        if (data.isEmpty()) return
        val opcode = data[0]
        Log.d(TAG, "pdu received ${data.joinToString(" ") { String.format("%02X", it) }}")
        if (opcode == 0x1B.toByte()) {
            // Notification PDUs are unsolicited: never enqueue them for a response waiter.
            if (data.size >= 3) {
                val handle = data[1]
                val value = if (data.size > 3) data.copyOfRange(3, data.size) else ByteArray(0)
                Log.d(TAG, "notification/indication handle=0x${String.format("%02X", handle)} value=${value.toHexString()}")
                try {
                    onNotificationReceived?.invoke(handle, value)
                } catch (t: Throwable) {
                    Log.e(TAG, "onNotificationReceived threw: ${t.message}", t)
                }
            } else {
                Log.w(TAG, "notification PDU too short: ${data.joinToString(" ") { String.format("%02X", it) }}")
            }
        } else {
            enqueueResponse(opcode, data)
        }
    }

    private fun enqueueResponse(opcode: Byte, data: ByteArray) {
        val responseOpcode = if (opcode == ERROR_PDU_OPCODE) {
            if (data.size < 2) return
            when (data[1].toInt() and 0xff) {
                0x0a -> 0x0b.toByte()
                0x12 -> 0x13.toByte()
                else -> return
            }
        } else opcode
        val queue = responseQueues.computeIfAbsent(responseOpcode) { LinkedBlockingQueue(MAX_RESPONSE_QUEUE_SIZE) }
        if (!queue.offer(data)) {
            queue.poll()
            queue.offer(data)
        }
    }

    private fun runReaderLoop(generation: Int, socket: BluetoothSocket) {
        val input = socket.inputStream
        val buffer = ByteArray(512)

        while (readerRunning.get() && readerGeneration.get() == generation &&
            sessionGeneration.get() == generation) {
            try {
                val len = input.read(buffer)
                if (len == -1) {
                    Log.w(TAG, "ATT input stream ended")
                    break
                }
                val data = buffer.copyOfRange(0, len)
                if (data.isEmpty()) continue

                if (readerGeneration.get() != generation || sessionGeneration.get() != generation) break
                dispatchIncomingPdu(data)
            } catch (e: Exception) {
                Log.e(TAG, "error in reader loop: ${e.message}", e)
                break
            }
        }
    }

    private fun waitForResponse(opcode: Byte, timeoutMillis: Long): ByteArray? {
        val queue = responseQueues.computeIfAbsent(opcode) { LinkedBlockingQueue(MAX_RESPONSE_QUEUE_SIZE) }
        return try {
            queue.poll(timeoutMillis, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        }
    }
}
