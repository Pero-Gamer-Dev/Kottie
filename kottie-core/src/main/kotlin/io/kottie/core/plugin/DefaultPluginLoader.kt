package io.kottie.core.plugin

import io.kottie.api.lifecycle.PluginLifecycle
import io.kottie.api.plugin.LoadedPlugin
import io.kottie.api.plugin.PluginDescription
import io.kottie.api.plugin.PluginInstanceFactory
import io.kottie.api.plugin.PluginLoadReport
import io.kottie.api.plugin.PluginLoader
import io.kottie.api.plugin.PluginState
import io.kottie.api.plugin.PluginResourceRegistry
import io.kottie.core.plugin.descriptor.KottiePropertiesDescriptorParser
import io.kottie.core.plugin.descriptor.KottieYamlDescriptorParser
import io.kottie.core.plugin.descriptor.PluginDescriptorParser
import org.slf4j.LoggerFactory
import java.net.URLClassLoader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.jar.JarFile

/**
 * Production-oriented plugin loader with jar/dir discovery, per-plugin classloaders,
 * transactional enable/reload, and exception-safe cleanup (Kottie 3.0.1).
 */
class DefaultPluginLoader(
    private val dataFolderRoot: Path? = null,
    private val parentClassLoader: ClassLoader = DefaultPluginLoader::class.java.classLoader
) : PluginLoader {

    private val log = LoggerFactory.getLogger(DefaultPluginLoader::class.java)

    private class Handle(
        override val description: PluginDescription,
        override var state: PluginState = PluginState.LOADED,
        override var instance: Any? = null,
        override var dataFolder: Path? = null,
        override var failureReason: String? = null,
        override var sourcePath: Path? = null,
        override val resources: PluginResourceRegistry = PluginResourceRegistryImpl(),
        var classLoader: URLClassLoader? = null
    ) : LoadedPlugin

    private val plugins = ConcurrentHashMap<String, Handle>()
    private val factories = CopyOnWriteArrayList<PluginInstanceFactory>()

    init {
        factories.add(PluginInstanceFactory { description, _ ->
            val main = description.mainClass ?: return@PluginInstanceFactory null
            val handle = plugins[description.id]
            val loader = handle?.classLoader ?: parentClassLoader
            try {
                val clazz = Class.forName(main, true, loader)
                val ctor = clazz.constructors.firstOrNull { it.parameterCount == 0 }
                    ?: return@PluginInstanceFactory null
                ctor.newInstance()
            } catch (t: Throwable) {
                log.debug("Main class factory failed for {}: {}", description.id, t.message)
                null
            }
        })
    }

    override fun addInstanceFactory(factory: PluginInstanceFactory) {
        factories.add(0, factory)
    }

    override fun register(
        description: PluginDescription,
        instance: Any?,
        dataFolder: Path?,
        sourcePath: Path?
    ): LoadedPlugin {
        require(description.id.isNotBlank()) { "plugin id blank" }
        val folder = dataFolder ?: defaultDataFolder(description.id)
        folder?.let { Files.createDirectories(it) }
        val h = Handle(
            description = description,
            state = PluginState.LOADED,
            instance = instance,
            dataFolder = folder,
            sourcePath = sourcePath
        )
        val existing = plugins.putIfAbsent(description.id, h)
        require(existing == null) { "plugin already registered: ${description.id}" }
        return h
    }

    override fun discover(
        description: PluginDescription,
        dataFolder: Path?,
        sourcePath: Path?
    ): LoadedPlugin {
        require(description.id.isNotBlank())
        val folder = dataFolder ?: defaultDataFolder(description.id)
        folder?.let { Files.createDirectories(it) }
        val h = Handle(
            description = description,
            state = PluginState.DISCOVERED,
            instance = null,
            dataFolder = folder,
            sourcePath = sourcePath
        )
        val existing = plugins.putIfAbsent(description.id, h)
        require(existing == null) { "plugin already registered: ${description.id}" }
        return h
    }

    private val descriptorParsers: List<PluginDescriptorParser> = listOf(
        KottieYamlDescriptorParser(),
        KottiePropertiesDescriptorParser()
    )

    override fun parseDescriptor(text: String): PluginDescription =
        KottieYamlDescriptorParser().parse(text)

    fun parseDescriptor(fileName: String, text: String): PluginDescription {
        val parser = descriptorParsers.firstOrNull { it.supports(fileName) }
            ?: KottieYamlDescriptorParser()
        return parser.parse(text)
    }

    override fun readDescriptorFrom(path: Path): PluginDescription {
        require(Files.exists(path)) { "path does not exist: $path" }
        return if (Files.isDirectory(path)) {
            val file = DESCRIPTOR_NAMES.firstNotNullOfOrNull { name ->
                val p = path.resolve(name)
                if (Files.isRegularFile(p)) p else null
            } ?: error("no plugin descriptor in directory $path")
            val bytes = Files.readAllBytes(file)
            if (bytes.size > KottieYamlDescriptorParser.MAX_DESCRIPTOR_BYTES) {
                error("descriptor too large in $file")
            }
            parseDescriptor(file.fileName.toString(), bytes.toString(StandardCharsets.UTF_8))
        } else {
            JarFile(path.toFile()).use { jar ->
                val entry = DESCRIPTOR_NAMES.firstNotNullOfOrNull { name -> jar.getJarEntry(name) }
                    ?: error("no plugin descriptor in jar $path")
                jar.getInputStream(entry).use { input ->
                    val bytes = input.readBytes()
                    if (bytes.size > KottieYamlDescriptorParser.MAX_DESCRIPTOR_BYTES) {
                        error("descriptor too large in $path")
                    }
                    parseDescriptor(
                        entry.name.substringAfterLast('/'),
                        bytes.toString(StandardCharsets.UTF_8)
                    )
                }
            }
        }
    }

    override fun loadFromPath(path: Path): LoadedPlugin {
        val absolute = path.toAbsolutePath().normalize()
        val description = readDescriptorFrom(absolute)
        if (plugins.containsKey(description.id)) {
            error("plugin already registered: ${description.id}")
        }
        val folder = defaultDataFolder(description.id)
        folder?.let { Files.createDirectories(it) }

        val loader: URLClassLoader = when {
            Files.isRegularFile(absolute) && absolute.fileName.toString().endsWith(".jar", true) -> {
                URLClassLoader(arrayOf(absolute.toUri().toURL()), parentClassLoader)
            }
            Files.isDirectory(absolute) -> {
                URLClassLoader(arrayOf(absolute.toUri().toURL()), parentClassLoader)
            }
            else -> error("unsupported plugin source (not jar or directory): $absolute")
        }

        val h = Handle(
            description = description,
            state = PluginState.LOADED,
            instance = null,
            dataFolder = folder,
            sourcePath = absolute,
            classLoader = loader
        )
        val existing = plugins.putIfAbsent(description.id, h)
        if (existing != null) {
            try { loader.close() } catch (_: Throwable) {}
            error("plugin already registered: ${description.id}")
        }
        log.info("Loaded plugin {} v{} from {}", description.id, description.version, absolute)
        return h
    }

    override fun loadFromDirectory(directory: Path): PluginLoadReport {
        require(Files.isDirectory(directory)) { "not a directory: $directory" }
        val loaded = mutableListOf<String>()
        val failed = linkedMapOf<String, String>()
        val children = Files.list(directory).use { stream ->
            stream.sorted(Comparator.comparing { it.fileName.toString() }).toList()
        }
        for (child in children) {
            val name = child.fileName.toString()
            val isJar = Files.isRegularFile(child) && name.endsWith(".jar", true)
            val isDir = Files.isDirectory(child) && DESCRIPTOR_NAMES.any {
                Files.isRegularFile(child.resolve(it))
            }
            if (!isJar && !isDir) continue
            try {
                val plugin = loadFromPath(child)
                loaded.add(plugin.description.id)
            } catch (t: Throwable) {
                failed[name] = t.message ?: t::class.simpleName ?: "error"
                log.warn("Failed to load plugin from {}: {}", child, t.message)
            }
        }
        return PluginLoadReport(loaded = loaded, failed = failed)
    }

    override suspend fun reload(pluginId: String): Boolean {
        val existing = plugins[pluginId] ?: return false
        val source = existing.sourcePath ?: run {
            existing.failureReason = "no sourcePath for reload"
            return false
        }
        val candidate: Handle
        try {
            val description = readDescriptorFrom(source)
            if (description.id != pluginId) {
                log.error("Reload source id mismatch: expected {}, got {}", pluginId, description.id)
                return false
            }
            val loader = when {
                Files.isRegularFile(source) && source.fileName.toString().endsWith(".jar", true) ->
                    URLClassLoader(arrayOf(source.toUri().toURL()), parentClassLoader)
                Files.isDirectory(source) ->
                    URLClassLoader(arrayOf(source.toUri().toURL()), parentClassLoader)
                else -> return false
            }
            candidate = Handle(
                description = description,
                state = PluginState.LOADED,
                instance = null,
                dataFolder = existing.dataFolder,
                sourcePath = source,
                classLoader = loader
            )
        } catch (t: Throwable) {
            log.error("Reload staging failed for {}", pluginId, t)
            return false
        }
        val activationOk = try {
            activateHandle(candidate)
        } catch (t: Throwable) {
            log.error("Reload activation failed for {}", pluginId, t)
            false
        }
        if (!activationOk) {
            try { candidate.resources.closeAll() } catch (_: Throwable) {}
            closeClassLoader(candidate)
            return false
        }
        plugins[pluginId] = candidate
        try {
            if (existing.state == PluginState.ENABLED) {
                try {
                    (existing.instance as? PluginLifecycle)?.onDisable(Duration.ofSeconds(5))
                } catch (t: Throwable) {
                    log.warn("Old plugin onDisable failed during reload of {}", pluginId, t)
                }
                try { existing.resources.closeAll() } catch (t: Throwable) {
                    log.warn("Old plugin resource cleanup failed during reload of {}", pluginId, t)
                }
            }
            closeClassLoader(existing)
        } catch (t: Throwable) {
            log.warn("Post-swap cleanup of old plugin {} had errors", pluginId, t)
        }
        return true
    }

    override fun unload(pluginId: String): Boolean {
        val h = plugins[pluginId] ?: return false
        if (h.state == PluginState.ENABLED) {
            throw IllegalStateException("disable plugin before unload: $pluginId")
        }
        val dependents = plugins.values.filter { other ->
            other.state == PluginState.ENABLED &&
                other.description.id != pluginId &&
                pluginId in other.description.depend
        }
        if (dependents.isNotEmpty()) {
            val names = dependents.joinToString { it.description.id }
            throw IllegalStateException(
                "cannot unload $pluginId: enabled dependents require it: $names"
            )
        }
        closeClassLoader(h)
        plugins.remove(pluginId)
        return true
    }

    override fun get(pluginId: String): LoadedPlugin? = plugins[pluginId]
    override fun plugins(): Collection<LoadedPlugin> = plugins.values.toList()

    override fun resolveLoadOrder(): List<String> {
        val ids = plugins.keys.sorted()
        val idSet = ids.toSet()
        val predecessors = HashMap<String, MutableSet<String>>()
        ids.forEach { predecessors[it] = sortedSetOf() }
        for (id in ids) {
            val desc = plugins[id]!!.description
            for (d in desc.depend) {
                if (d !in idSet) throw IllegalStateException("missing hard dependency $d for $id")
                predecessors.getValue(id).add(d)
            }
            for (d in desc.softDepend) {
                if (d in idSet) predecessors.getValue(id).add(d)
            }
            for (later in desc.loadBefore) {
                if (later in idSet) predecessors.getValue(later).add(id)
            }
        }
        val result = ArrayList<String>()
        val visiting = LinkedHashSet<String>()
        val visited = HashSet<String>()
        fun visit(id: String) {
            if (id in visited) return
            if (id in visiting) throw IllegalStateException("plugin dependency cycle at $id")
            visiting.add(id)
            predecessors[id].orEmpty().sorted().forEach { visit(it) }
            visiting.remove(id)
            visited.add(id)
            result.add(id)
        }
        ids.forEach { visit(it) }
        return result
    }

    override suspend fun enableAll(): List<String> {
        val failed = mutableListOf<String>()
        for (id in resolveLoadOrder()) {
            if (!enable(id)) failed.add(id)
        }
        return failed
    }

    override suspend fun disableAll() {
        for (id in resolveLoadOrder().asReversed()) {
            disable(id)
        }
    }

    override suspend fun enable(pluginId: String): Boolean {
        val h = plugins[pluginId] ?: return false
        if (h.state == PluginState.ENABLED) return true
        for (dep in h.description.depend) {
            val d = plugins[dep]
            if (d == null) {
                h.state = PluginState.FAILED
                h.failureReason = "missing hard dependency $dep"
                return false
            }
            if (d.state != PluginState.ENABLED) {
                h.state = PluginState.FAILED
                h.failureReason = "hard dependency $dep not enabled (state=${d.state})"
                return false
            }
        }
        return activateHandle(h)
    }

    private suspend fun activateHandle(h: Handle): Boolean {
        val pluginId = h.description.id
        return try {
            if (h.instance == null) {
                for (factory in factories) {
                    val created = factory.create(h.description, h.dataFolder)
                    if (created != null) {
                        h.instance = created
                        break
                    }
                }
            }
            if (h.description.mainClass != null && h.instance == null) {
                h.state = PluginState.FAILED
                h.failureReason = "no instance created for main class ${h.description.mainClass}"
                return false
            }
            val lifecycle = h.instance as? PluginLifecycle
            lifecycle?.onEnable()
            h.state = PluginState.ENABLED
            h.failureReason = null
            true
        } catch (t: Throwable) {
            log.error("Failed to enable plugin {}", pluginId, t)
            h.state = PluginState.FAILED
            h.failureReason = t.message ?: t::class.simpleName
            try { h.resources.closeAll() } catch (cleanup: Throwable) {
                log.warn("Resource rollback after failed enable of {} failed", pluginId, cleanup)
            }
            false
        }
    }

    override suspend fun disable(pluginId: String): Boolean {
        val h = plugins[pluginId] ?: return false
        if (h.state != PluginState.ENABLED) return true
        var lifecycleError: Throwable? = null
        try {
            try {
                (h.instance as? PluginLifecycle)?.onDisable(Duration.ofSeconds(5))
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                lifecycleError = t
                log.error("onDisable failed for plugin {}", pluginId, t)
            }
        } finally {
            val closeErrors = try {
                h.resources.closeAll()
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                listOf(t)
            }
            if (closeErrors.isNotEmpty()) {
                log.warn(
                    "Plugin {} resource cleanup: {} error(s): {}",
                    pluginId,
                    closeErrors.size,
                    closeErrors.first().message
                )
            }
        }
        if (lifecycleError != null) {
            h.state = PluginState.FAILED
            h.failureReason = lifecycleError.message ?: lifecycleError::class.simpleName
            return false
        }
        h.state = PluginState.DISABLED
        return true
    }

    private fun defaultDataFolder(pluginId: String): Path? =
        dataFolderRoot?.resolve(pluginId)

    private fun closeClassLoader(h: Handle) {
        val cl = h.classLoader
        h.classLoader = null
        if (cl != null) {
            try {
                cl.close()
            } catch (t: Throwable) {
                log.warn("ClassLoader close failed for plugin {}: {}", h.description.id, t.message)
            }
        }
    }

    companion object {
        val DESCRIPTOR_NAMES = listOf(
            "plugin.kottie",
            "kottie-plugin.properties",
            "plugin.yml"
        )
    }
}
