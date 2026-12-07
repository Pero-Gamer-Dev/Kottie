package io.kottie.api.plugin

/**
 * Plugin-owned resources closed on disable/unload.
 * Closing is idempotent; failures are collected and do not stop cleanup.
 */
interface PluginResourceRegistry {
    fun register(resource: AutoCloseable)
    fun unregister(resource: AutoCloseable): Boolean
    suspend fun closeAll(): List<Throwable>
}
