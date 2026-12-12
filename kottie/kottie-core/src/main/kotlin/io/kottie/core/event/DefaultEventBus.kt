package io.kottie.core.event

import io.kottie.api.event.EventBus
import io.kottie.api.event.EventBusMetrics
import io.kottie.api.event.EventCategory
import io.kottie.api.event.KottieEvent
import io.kottie.api.event.Subscription
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Event bus implementing observation vs decision delivery contracts.
 *
 * Observation: handlers invoked on emit (deterministic), plus SharedFlow fan-out.
 * Decision: per-type ordered handler list; emit() suspends until all complete.
 */
class DefaultEventBus(
    private val scope: CoroutineScope
) : EventBus {

    private val log = LoggerFactory.getLogger(DefaultEventBus::class.java)

    private val emitted = AtomicLong(0)
    private val delivered = AtomicLong(0)
    private val dropped = AtomicLong(0)
    private val handlerFailures = AtomicLong(0)
    private val activeSubs = AtomicInteger(0)

    private val observationFlows =
        ConcurrentHashMap<Class<out KottieEvent>, MutableSharedFlow<KottieEvent>>()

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

    @Suppress("UNCHECKED_CAST")
    private fun observationFlow(type: Class<out KottieEvent>): MutableSharedFlow<KottieEvent> {
        return observationFlows.computeIfAbsent(type) {
            MutableSharedFlow(
                replay = 0,
                extraBufferCapacity = 64,
                onBufferOverflow = BufferOverflow.DROP_OLDEST
            )
        }
    }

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

        // Optional SharedFlow collector for Flow-style consumers / diagnostics
        val observationJob: Job = scope.launch {
            observationFlow(type).collect { event ->
                if (event.category != EventCategory.OBSERVATION) return@collect
                // Handlers are invoked from emitObservation; flow is informational fan-out only
            }
        }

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
                    observationJob.cancel()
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
            try {
                h.handler(event)
                delivered.incrementAndGet()
            } catch (t: Throwable) {
                handlerFailures.incrementAndGet()
                log.error("Observation handler for ${type.simpleName} failed", t)
            }
        }
        // Fan-out for any external SharedFlow collectors
        val flow = observationFlow(type)
        if (!flow.tryEmit(event)) {
            dropped.incrementAndGet()
            log.warn("Observation flow buffer full: {}", type.simpleName)
        }
    }

    private suspend fun emitDecision(event: KottieEvent) {
        val type = event.javaClass
        val handlers = decisionHandlers[type] ?: return
        val mutex = decisionMutexes.computeIfAbsent(type) { Mutex() }
        mutex.withLock {
            val snapshot = handlers.toList()
            for (h in snapshot) {
                try {
                    h.handler(event)
                    delivered.incrementAndGet()
                } catch (t: Throwable) {
                    handlerFailures.incrementAndGet()
                    log.error("Decision handler for ${type.simpleName} failed", t)
                }
            }
        }
    }

    override fun metrics(): EventBusMetrics = EventBusMetrics(
        emitted = emitted.get(),
        delivered = delivered.get(),
        dropped = dropped.get(),
        handlerFailures = handlerFailures.get(),
        activeSubscriptions = activeSubs.get()
    )
}
