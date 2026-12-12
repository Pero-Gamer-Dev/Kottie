package io.kottie.ecs

import io.kottie.api.ecs.Component
import io.kottie.api.ecs.ComponentKey
import io.kottie.api.ecs.ComponentRegistry
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe component key registry. Rejects conflicting registrations.
 *
 * [ComponentKey] is a data class (equal by [ComponentKey.id]). Conflicts are
 * detected when an id is already registered to a **different instance** (or
 * any prior registration), not via data-class equality alone.
 */
class DefaultComponentRegistry : ComponentRegistry {

    private val byId = ConcurrentHashMap<String, ComponentKey<*>>()

    override fun <T : Component> register(key: ComponentKey<T>): ComponentKey<T> {
        val existing = byId.putIfAbsent(key.id, key)
        if (existing != null) {
            // Same instance re-register is idempotent; another instance with the same id is a conflict.
            if (existing === key) {
                @Suppress("UNCHECKED_CAST")
                return existing as ComponentKey<T>
            }
            throw IllegalStateException(
                "ComponentKey id '${key.id}' is already registered to a different key"
            )
        }
        return key
    }

    override fun isRegistered(id: String): Boolean = byId.containsKey(id)

    override fun find(id: String): ComponentKey<*>? = byId[id]

    override fun allKeys(): Set<ComponentKey<*>> = byId.values.toSet()
}
