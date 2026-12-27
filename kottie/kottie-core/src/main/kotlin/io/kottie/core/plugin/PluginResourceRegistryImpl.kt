package io.kottie.core.plugin

import io.kottie.api.plugin.PluginResourceRegistry
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Thread-safe resource registry with OPEN → CLOSING → CLOSED state machine (K301-26).
 *
 * Registration after close is rejected. closeAll is idempotent, closes in reverse
 * registration order, and aggregates ordinary failures without swallowing fatal errors.
 */
class PluginResourceRegistryImpl : PluginResourceRegistry {

    private enum class State { OPEN, CLOSING, CLOSED }

    private val lock = Any()
    private var state: State = State.OPEN
    private val resources = CopyOnWriteArrayList<AutoCloseable>()

    override fun register(resource: AutoCloseable) {
        synchronized(lock) {
            when (state) {
                State.OPEN -> resources.add(resource)
                State.CLOSING, State.CLOSED -> {
                    // Reject: close immediately so caller does not leak
                    try {
                        resource.close()
                    } catch (t: Throwable) {
                        if (t is VirtualMachineError) throw t
                    }
                    throw IllegalStateException("PluginResourceRegistry is ${state.name}; registration rejected")
                }
            }
        }
    }

    override fun unregister(resource: AutoCloseable): Boolean {
        synchronized(lock) {
            return resources.remove(resource)
        }
    }

    override suspend fun closeAll(): List<Throwable> {
        val snapshot: List<AutoCloseable>
        synchronized(lock) {
            if (state == State.CLOSED) return emptyList()
            state = State.CLOSING
            snapshot = resources.toList()
            resources.clear()
        }
        val errors = mutableListOf<Throwable>()
        for (r in snapshot.asReversed()) {
            try {
                r.close()
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                errors.add(t)
            }
        }
        synchronized(lock) {
            state = State.CLOSED
        }
        return errors
    }

    /** Test/diagnostic: current state name. */
    fun stateName(): String = synchronized(lock) { state.name }
}
