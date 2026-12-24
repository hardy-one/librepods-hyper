package me.kavishdevar.librepods.services

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test

class SmartRoutingTimeoutTest {
    @Test fun earlyTimeoutWaitsForDeadline() {
        val now = AtomicLong(0)
        val a = SmartRoutingArbitrator({ now.get() }, 1)
        val request = a.start(listOf("AA:BB:CC:DD:EE:FF"), 1, false)!!
        now.set(3900)
        val result = AtomicReference<SmartRoutingArbitrator.Result?>()
        val started = CountDownLatch(1)
        val thread = Thread { started.countDown(); result.set(a.timeout(request.id)) }
        thread.start(); assertTrue(started.await(1, TimeUnit.SECONDS))
        Thread.sleep(20)
        assertTrue(thread.isAlive)
        now.set(4000)
        thread.join(1000)
        assertFalse(thread.isAlive)
        assertEquals(SmartRoutingArbitrator.Outcome.TIMED_OUT, result.get()!!.outcome)
    }
    @Test fun cancellationWakesEarlyTimeoutWaiter() {
        val now = AtomicLong(0)
        val a = SmartRoutingArbitrator({ now.get() }, 1)
        val request = a.start(listOf("AA:BB:CC:DD:EE:FF"), 1, false)!!
        now.set(1000)
        val started = CountDownLatch(1)
        val thread = Thread { started.countDown(); a.timeout(request.id) }
        thread.start(); assertTrue(started.await(1, TimeUnit.SECONDS))
        a.cancel(); thread.join(1000)
        assertFalse(thread.isAlive)
        assertNull(a.pending)
    }
}
