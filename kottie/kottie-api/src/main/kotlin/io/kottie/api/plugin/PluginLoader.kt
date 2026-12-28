package io.kottie.api.plugin

import java.nio.file.Path

/**
 * Declared plugin metadata (similar in spirit to plugin.yml / plugin.kottie).
 */
data class PluginDescription(
    val id: String,
    val name: String,
    val version: String,
    val mainClass: String? = null,
    val authors: List<String> = emptyList(),
    val depend: List<String> = emptyList(),
    val softDepend: List<String> = emptyList(),
    val loadBefore: List<String> = emptyList(),
    val description: String = "",
    val apiVersion: String? = null
)

enum class PluginState {
    DISCOVERED,
    LOADED,
    ENABLED,
    DISABLED,
    FAILED
}

/**
 * Loaded plugin handle.
 */
interface LoadedPlugin {
    val description: PluginDescription
    val state: PluginState
    val instance: Any?
    val dataFolder: Path?
    val failureReason: String?
    /** Jar or class root this plugin was loaded from, if any. */
    val sourcePath: Path?
    /** Plugin-owned resources closed on disable. */
    val resources: PluginResourceRegistry
}

/**
 * Creates plugin instances from a [PluginDescription].
 */
fun interface PluginInstanceFactory {
    /**
     * @return plugin instance or null if this factory cannot handle the description
     */
    fun create(description: PluginDescription, dataFolder: Path?): Any?
}

/**
 * Result of scanning a plugins directory.
 */
data class PluginLoadReport(
    val loaded: List<String>,
    val failed: Map<String, String>
)

/**
 * Full-featured plugin loader for Kottie-hosted plugins.
 *
 * Capabilities:
 * - Descriptor parse (`plugin.kottie` / simple key:value)
 * - Directory + jar discovery
 * - Per-plugin [java.net.URLClassLoader] when loading jars (parent = app classloader)
 * - Dependency / loadBefore order, enable/disable/reload
 * - Data folders under a configurable root
 *
 * Not a Paper PluginClassLoader: no bytecode remapping, no server-package sealing,
 * no multi-release isolation beyond a child URLClassLoader.
 */
interface PluginLoader {
    fun register(
        description: PluginDescription,
        instance: Any? = null,
        dataFolder: Path? = null,
        sourcePath: Path? = null
    ): LoadedPlugin

    fun unload(pluginId: String): Boolean
    fun get(pluginId: String): LoadedPlugin?
    fun plugins(): Collection<LoadedPlugin>

    fun addInstanceFactory(factory: PluginInstanceFactory)

    fun discover(
        description: PluginDescription,
        dataFolder: Path? = null,
        sourcePath: Path? = null
    ): LoadedPlugin

    fun parseDescriptor(text: String): PluginDescription

    /**
     * Read `plugin.kottie` (or fallback names) from a jar or directory.
     */
    fun readDescriptorFrom(path: Path): PluginDescription

    /**
     * Discover all plugins in [directory] (*.jar and subdirs with plugin.kottie).
     * Does not enable them.
     */
    fun loadFromDirectory(directory: Path): PluginLoadReport

    /**
     * Load a single jar or plugin directory. Does not enable.
     */
    fun loadFromPath(path: Path): LoadedPlugin

    /**
     * Disable → unload → loadFromPath → enable for an existing plugin id
     * (uses its [LoadedPlugin.sourcePath]).
     */
    suspend fun reload(pluginId: String): Boolean

    suspend fun enableAll(): List<String>
    suspend fun disableAll()
    suspend fun enable(pluginId: String): Boolean
    suspend fun disable(pluginId: String): Boolean

    fun resolveLoadOrder(): List<String>
}
