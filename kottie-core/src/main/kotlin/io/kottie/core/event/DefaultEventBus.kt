package io.kottie.core.event

import io.kottie.api.event.EventBus
import io.kottie.api.event.EventBusMetrics
import io.kottie.api.event.EventCategory
import io.kottie.api.event.KottieEvent
import io.kottie.api.event.Subscription
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Event bus implementing the 3.0.1 observation vs decision delivery contracts.
 *
 * Observation: handlers invoked inline on emit (deterministic registration order).
 * Decision: per-type ordered handler list; emit() suspends until all complete.
 *
 * Exception policy: CancellationException is rethrown; VirtualMachineError /
 * LinkageError and other fatal JVM errors are not swallowed. Ordinary handler
 * failures are isolated and counted.
 */
class DefaultEventBus(
    @Suppress("UNUSED_PARAMETER") private val scope: CoroutineScope
) : EventBus {

    private val log = LoggerFactory.getLogger(DefaultEventBus::class.java)

    private val emitted = AtomicLong(0)
    private val delivered = AtomicLong(0)
    private val handlerFailures = AtomicLong(0)
    private val activeSubs = AtomicInteger(0)

    private data class ObservationHandler(
        val handler: suspend (KottieEvent) -> Unit
    )

    private val observationHandlers =
        ConcurrentHashMap<Class<out KottieEvent>, CopyOnWriteArrayList<ObservationHandler>>()

    private data class DecisionHandler(
        val priority: Int,
        val order: Long,
        val handler: suspend (KottieEvent) -> Unit
    )

    private val decisionHandlers =
        ConcurrentHashMap<Class<out KottieEvent>, CopyOnWriteArrayList<DecisionHandler>>()
    private val decisionMutexes =
        ConcurrentHashMap<Class<out KottieEvent>, Mutex>()
    private val registrationOrder = AtomicLong(0)

    override fun <E : KottieEvent> subscribe(
        type: Class<E>,
        priority: Int,
        handler: suspend (E) -> Unit
    ): Subscription {
        activeSubs.incrementAndGet()

        @Suppress("UNCHECKED_CAST")
        val obsHandler = ObservationHandler(handler as suspend (KottieEvent) -> Unit)
        val obsList = observationHandlers.computeIfAbsent(type) { CopyOnWriteArrayList() }
        obsList.add(obsHandler)

        val decisionList = decisionHandlers.computeIfAbsent(type) { CopyOnWriteArrayList() }
        @Suppress("UNCHECKED_CAST")
        val decisionHandler = DecisionHandler(
            priority = priority,
            order = registrationOrder.getAndIncrement(),
            handler = handler as suspend (KottieEvent) -> Unit
        )
        decisionList.add(decisionHandler)
        decisionList.sortWith(compareByDescending<DecisionHandler> { it.priority }.thenBy { it.order })

        return object : Subscription {
            private val closed = AtomicBoolean(false)
            override val isClosed: Boolean get() = closed.get()
            override fun close() {
                if (closed.compareAndSet(false, true)) {
                    obsList.remove(obsHandler)
                    decisionList.remove(decisionHandler)
                    activeSubs.decrementAndGet()
                }
            }
        }
    }

    override suspend fun <E : KottieEvent> emit(event: E) {
        emitted.incrementAndGet()
        when (event.category) {
            EventCategory.OBSERVATION -> emitObservation(event)
            EventCategory.DECISION -> emitDecision(event)
        }
    }

    private suspend fun emitObservation(event: KottieEvent) {
        val type = event.javaClass
        val handlers = observationHandlers[type]?.toList().orEmpty()
        for (h in handlers) {
            safeInvoke(type.simpleName, "observation", h.handler, event)
        }
    }

    private suspend fun emitDecision(event: KottieEvent) {
        val type = event.javaClass
        val handlers = decisionHandlers[type] ?: return
        val mutex = decisionMutexes.computeIfAbsent(type) { Mutex() }
        mutex.withLock {
            val snapshot = handlers.toList()
            for (h in snapshot) {
                safeInvoke(type.simpleName, "decision", h.handler, event)
            }
        }
    }

    /**
     * Invoke a handler with the 3.0.1 exception policy.
     * - CancellationException: rethrow
     * - Fatal JVM errors: rethrow
     * - Ordinary Throwable: isolate, count, log
     */
    private suspend fun safeInvoke(
        eventName: String,
        kind: String,
        handler: suspend (KottieEvent) -> Unit,
        event: KottieEvent
    ) {
        try {
            handler(event)
            delivered.incrementAndGet()
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            if (isFatal(t)) throw t
            handlerFailures.incrementAndGet()
            log.error("$kind handler for $eventName failed", t)
        }
    }

    private fun isFatal(t: Throwable): Boolean =
        t is VirtualMachineError || t is LinkageError || t is InterruptedException

    override fun metrics(): EventBusMetrics = EventBusMetrics(
        emitted = emitted.get(),
        delivered = delivered.get(),
        dropped = 0L, // no lossy buffer under 3.0.1 inline observation contract
        handlerFailures = handlerFailures.get(),
        activeSubscriptions = activeSubs.get()
    )
}
