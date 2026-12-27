package io.kottie.api.event

/**
 * Typed event bus with explicit subscription ownership and delivery contracts.
 *
 * ## Delivery guarantees (per [EventCategory]) — Kottie 3.0.1
 *
 * - **OBSERVATION**: handlers are invoked **inline** by [emit] in registration order
 *   (deterministic, same calling coroutine). Ordinary handler exceptions are isolated
 *   and do not prevent subsequent handlers. There is no hidden buffer or drop policy
 *   for the primary observation path.
 * - **DECISION**: sequential delivery for a single emission; never silently dropped.
 *   [emit] suspends until all registered handlers for that event have completed
 *   (or failed in isolation). Decision emission for a given event type is serialized.
 *
 * Ordering: handlers for a single emission run in descending priority, then
 * registration order. OBSERVATION events do not guarantee global order across
 * concurrent emitters.
 *
 * ## Exception policy
 *
 * - [kotlinx.coroutines.CancellationException] is always rethrown (cancellation propagates).
 * - Fatal JVM errors ([VirtualMachineError], [LinkageError], and related) are not swallowed.
 * - Ordinary handler exceptions are isolated, counted in metrics, and logged by the implementation.
 */
interface EventBus {

    /**
     * Subscribe to events of the given type.
     *
     * Handlers are registered for both observation and decision categories; only the
     * category matching the emitted event is invoked.
     *
     * @param type event class
     * @param priority higher values run earlier for DECISION events (default 0)
     * @param handler suspending handler; ordinary exceptions are isolated and do not
     *                cancel other handlers or the bus
     */
    fun <E : KottieEvent> subscribe(
        type: Class<E>,
        priority: Int = 0,
        handler: suspend (E) -> Unit
    ): Subscription

    /**
     * Emit an event according to its [KottieEvent.category] contract.
     * Observation handlers run inline; decision handlers are ordered and awaited.
     */
    suspend fun <E : KottieEvent> emit(event: E)

    /**
     * Snapshot of bus metrics (optional; may be zeroed if not instrumented).
     */
    fun metrics(): EventBusMetrics = EventBusMetrics()
}

/**
 * Basic counters exposed for diagnostics and tests.
 *
 * [dropped] is retained for binary compatibility but is always zero under the
 * 3.0.1 inline-observation contract (no lossy buffer on the primary path).
 */
data class EventBusMetrics(
    val emitted: Long = 0,
    val delivered: Long = 0,
    val dropped: Long = 0,
    val handlerFailures: Long = 0,
    val activeSubscriptions: Int = 0
)

/**
 * Convenience reified subscribe for Kotlin callers.
 */
inline fun <reified E : KottieEvent> EventBus.subscribe(
    priority: Int = 0,
    noinline handler: suspend (E) -> Unit
): Subscription = subscribe(E::class.java, priority, handler)
