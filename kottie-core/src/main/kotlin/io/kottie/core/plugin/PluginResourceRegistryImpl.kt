package io.kottie.core.plugin

import io.kottie.api.plugin.PluginResourceRegistry
import java.util.concurrent.CopyOnWriteArrayList

class PluginResourceRegistryImpl : PluginResourceRegistry {
    private val resources = CopyOnWriteArrayList<AutoCloseable>()

    override fun register(resource: AutoCloseable) {
        resources.add(resource)
    }

    override fun unregister(resource: AutoCloseable): Boolean =
        resources.remove(resource)

    override suspend fun closeAll(): List<Throwable> {
        val errors = mutableListOf<Throwable>()
        val snapshot = resources.toList()
        resources.clear()
        for (r in snapshot.asReversed()) {
            try {
                r.close()
            } catch (t: Throwable) {
                if (t is VirtualMachineError || t is ThreadDeath) throw t
                errors.add(t)
            }
        }
        return errors
    }
}
