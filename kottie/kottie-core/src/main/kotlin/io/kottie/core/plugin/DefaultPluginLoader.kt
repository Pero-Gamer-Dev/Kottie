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
 * Production-oriented plugin loader with jar/dir discovery and per-plugin classloaders.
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
        // Built-in: instantiate main class via plugin classloader / parent
        factories.add(PluginInstanceFactory { description, dataFolder ->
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
        factories.add(0, factory) // prefer host factories first
    }

    override fun register(
        description: PluginDescription,
        instance: Any?,
        dataFolder: Path?,
        sourcePath: Path?
    ): LoadedPlugin {
        require(description.id.isNotBlank()) { "plugin id blank" }
        require(!plugins.containsKey(description.id)) { "plugin already registered: ${description.id}" }
        val folder = dataFolder ?: defaultDataFolder(description.id)
        folder?.let { Files.createDirectories(it) }
        val h = Handle(
            description = description,
            state = PluginState.LOADED,
            instance = instance,
            dataFolder = folder,
            sourcePath = sourcePath
        )
        plugins[description.id] = h
        return h
    }

    override fun discover(
        description: PluginDescription,
        dataFolder: Path?,
        sourcePath: Path?
    ): LoadedPlugin {
        require(description.id.isNotBlank())
        require(!plugins.containsKey(description.id)) { "plugin already registered: ${description.id}" }
        val folder = dataFolder ?: defaultDataFolder(description.id)
        folder?.let { Files.createDirectories(it) }
        val h = Handle(
            description = description,
            state = PluginState.DISCOVERED,
            instance = null,
            dataFolder = folder,
            sourcePath = sourcePath
        )
        plugins[description.id] = h
        return h
    }

    private val descriptorParsers: List<PluginDescriptorParser> = listOf(
        KottieYamlDescriptorParser(),
        KottiePropertiesDescriptorParser()
    )

    override fun parseDescriptor(text: String): PluginDescription {
        // Default to YAML-shaped parser (supports block lists)
        return KottieYamlDescriptorParser().parse(text)
    }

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
            parseDescriptor(file.fileName.toString(), Files.readString(file, StandardCharsets.UTF_8))
        } else {
            JarFile(path.toFile()).use { jar ->
                val entry = DESCRIPTOR_NAMES.firstNotNullOfOrNull { name -> jar.getJarEntry(name) }
                    ?: error("no plugin descriptor in jar $path")
                jar.getInputStream(entry).use { input ->
                    parseDescriptor(entry.name.substringAfterLast('/'), input.readBytes().toString(StandardCharsets.UTF_8))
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

        var loader: URLClassLoader? = null
        if (Files.isRegularFile(absolute) && absolute.fileName.toString().endsWith(".jar", true)) {
            loader = URLClassLoader(
                arrayOf(absolute.toUri().toURL()),
                parentClassLoader
            )
        }

        val h = Handle(
            description = description,
            state = PluginState.LOADED,
            instance = null,
            dataFolder = folder,
            sourcePath = absolute,
            classLoader = loader
        )
        plugins[description.id] = h
        log.info("Loaded plugin {} v{} from {}", description.id, description.version, absolute)
        return h
    }

    override fun loadFromDirectory(directory: Path): PluginLoadReport {
        require(Files.isDirectory(directory)) { "not a directory: $directory" }
        val loaded = mutableListOf<String>()
        val failed = linkedMapOf<String, String>()

        Files.list(directory).use { stream ->
            stream.forEach { child ->
                val name = child.fileName.toString()
                val isJar = Files.isRegularFile(child) && name.endsWith(".jar", true)
                val isDir = Files.isDirectory(child) && DESCRIPTOR_NAMES.any {
                    Files.isRegularFile(child.resolve(it))
                }
                if (!isJar && !isDir) return@forEach
                try {
                    val plugin = loadFromPath(child)
                    loaded.add(plugin.description.id)
                } catch (t: Throwable) {
                    val key = name
                    failed[key] = t.message ?: t::class.simpleName ?: "error"
                    log.warn("Failed to load plugin from {}: {}", child, t.message)
                }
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
        disable(pluginId)
        closeClassLoader(existing)
        plugins.remove(pluginId)
        return try {
            loadFromPath(source)
            enable(pluginId)
        } catch (t: Throwable) {
            log.error("Reload failed for {}", pluginId, t)
            false
        }
    }

    override fun unload(pluginId: String): Boolean {
        val h = plugins[pluginId] ?: return false
        if (h.state == PluginState.ENABLED) {
            throw IllegalStateException("disable plugin before unload: $pluginId")
        }
        closeClassLoader(h)
        plugins.remove(pluginId)
        return true
    }

    override fun get(pluginId: String): LoadedPlugin? = plugins[pluginId]

    override fun plugins(): Collection<LoadedPlugin> = plugins.values.toList()

    override fun resolveLoadOrder(): List<String> {
        val ids = plugins.keys.toSet()
        val predecessors = HashMap<String, MutableSet<String>>()
        ids.forEach { predecessors[it] = mutableSetOf() }

        for (id in ids) {
            val desc = plugins[id]!!.description
            for (d in desc.depend) {
                if (d !in ids) {
                    throw IllegalStateException("missing hard dependency $d for $id")
                }
                predecessors.getValue(id).add(d)
            }
            for (d in desc.softDepend) {
                if (d in ids) predecessors.getValue(id).add(d)
            }
            for (later in desc.loadBefore) {
                if (later in ids) predecessors.getValue(later).add(id)
            }
        }

        val result = ArrayList<String>()
        val visiting = LinkedHashSet<String>()
        val visited = HashSet<String>()

        fun visit(id: String) {
            if (id in visited) return
            if (id in visiting) throw IllegalStateException("plugin dependency cycle at $id")
            visiting.add(id)
            predecessors[id].orEmpty().forEach { visit(it) }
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
        // Hard dependencies must already be ENABLED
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
            val lifecycle = h.instance as? PluginLifecycle
            lifecycle?.onEnable()
            h.state = PluginState.ENABLED
            h.failureReason = null
            true
        } catch (t: Throwable) {
            log.error("Failed to enable plugin {}", pluginId, t)
            h.state = PluginState.FAILED
            h.failureReason = t.message ?: t::class.simpleName
            false
        }
    }

    override suspend fun disable(pluginId: String): Boolean {
        val h = plugins[pluginId] ?: return false
        if (h.state != PluginState.ENABLED) return true
        return try {
            val lifecycle = h.instance as? PluginLifecycle
            lifecycle?.onDisable(Duration.ofSeconds(5))
            val closeErrors = h.resources.closeAll()
            if (closeErrors.isNotEmpty()) {
                log.warn(
                    "Plugin {} resource cleanup: {} error(s): {}",
                    pluginId,
                    closeErrors.size,
                    closeErrors.first().message
                )
            }
            h.state = PluginState.DISABLED
            true
        } catch (t: Throwable) {
            log.error("Failed to disable plugin {}", pluginId, t)
            h.state = PluginState.FAILED
            h.failureReason = t.message ?: t::class.simpleName
            false
        }
    }

    private fun defaultDataFolder(pluginId: String): Path? =
        dataFolderRoot?.resolve(pluginId)

    private fun closeClassLoader(h: Handle) {
        try {
            h.classLoader?.close()
        } catch (_: Throwable) {
        }
        h.classLoader = null
    }

    companion object {
        val DESCRIPTOR_NAMES = listOf(
            "plugin.kottie",
            "kottie-plugin.properties",
            "plugin.yml"
        )
    }
}
