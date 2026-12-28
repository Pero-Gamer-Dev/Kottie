package io.kottie.testkit

import io.kottie.api.event.EventCategory
import io.kottie.api.event.KottieEvent
import io.kottie.api.event.subscribe
import io.kottie.api.event.test.CancellableActionEvent
import io.kottie.api.event.test.TickObservationEvent
import io.kottie.core.event.DefaultEventBus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Acceptance tests for K301-01..03 EventBus contracts.
 */
class Stability301EventBusTest {

    private fun bus(): DefaultEventBus =
        DefaultEventBus(CoroutineScope(Dispatchers.Default + Job()))

    @Test
    fun `observation handlers run inline before emit returns`() = runBlocking {
        val bus = bus()
        val count = AtomicInteger(0)
        bus.subscribe<TickObservationEvent> {
            count.incrementAndGet()
        }
        bus.emit(TickObservationEvent(1))
        assertEquals(1, count.get())
        val m = bus.metrics()
        assertEquals(1L, m.emitted)
        assertEquals(1L, m.delivered)
        assertEquals(0L, m.dropped)
    }

    @Test
    fun `observation registration order is deterministic`() = runBlocking {
        val bus = bus()
        val order = CopyOnWriteArrayList<String>()
        bus.subscribe<TickObservationEvent> { order.add("a") }
        bus.subscribe<TickObservationEvent> { order.add("b") }
        bus.subscribe<TickObservationEvent> { order.add("c") }
        bus.emit(TickObservationEvent(1))
        assertEquals(listOf("a", "b", "c"), order.toList())
    }

    @Test
    fun `ordinary handler exception does not stop subsequent handlers`() = runBlocking {
        val bus = bus()
        val reached = AtomicInteger(0)
        bus.subscribe<CancellableActionEvent>(priority = 10) {
            throw RuntimeException("boom")
        }
        bus.subscribe<CancellableActionEvent>(priority = 0) {
            reached.incrementAndGet()
        }
        bus.emit(CancellableActionEvent("x"))
        assertEquals(1, reached.get())
        assertTrue(bus.metrics().handlerFailures >= 1)
    }

    @Test
    fun `cancellation exception propagates from handler`() = runBlocking {
        val bus = bus()
        bus.subscribe<TickObservationEvent> {
            throw CancellationException("cancel-me")
        }
        assertThrows(CancellationException::class.java) {
            runBlocking { bus.emit(TickObservationEvent(2)) }
        }
    }

    @Test
    fun `subscription close is idempotent and removes handler`() = runBlocking {
        val bus = bus()
        val count = AtomicInteger(0)
        val sub = bus.subscribe<TickObservationEvent> { count.incrementAndGet() }
        bus.emit(TickObservationEvent(1))
        assertEquals(1, count.get())
        sub.close()
        sub.close()
        assertTrue(sub.isClosed)
        bus.emit(TickObservationEvent(2))
        assertEquals(1, count.get())
    }

    @Test
    fun `decision handlers honor priority then registration order`() = runBlocking {
        val bus = bus()
        val order = CopyOnWriteArrayList<String>()
        bus.subscribe<CancellableActionEvent>(priority = 1) { order.add("low") }
        bus.subscribe<CancellableActionEvent>(priority = 10) { order.add("high") }
        bus.subscribe<CancellableActionEvent>(priority = 10) { order.add("high2") }
        bus.emit(CancellableActionEvent("x"))
        assertEquals(listOf("high", "high2", "low"), order.toList())
    }
}
