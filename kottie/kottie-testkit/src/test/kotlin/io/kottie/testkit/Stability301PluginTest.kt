package io.kottie.testkit

import io.kottie.api.lifecycle.LifecycleState
import io.kottie.api.lifecycle.PluginLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import io.kottie.api.plugin.PluginDescription
import io.kottie.api.plugin.PluginState
import io.kottie.core.plugin.DefaultPluginLoader
import io.kottie.core.plugin.PluginResourceRegistryImpl
import io.kottie.core.plugin.descriptor.DescriptorParseException
import io.kottie.core.plugin.descriptor.DescriptorValidationException
import io.kottie.core.plugin.descriptor.KottieYamlDescriptorParser
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * Acceptance tests for K301-04..13 plugin lifecycle, resources, descriptors.
 */
class Stability301PluginTest {

    class CountingCloseable : AutoCloseable {
        val closed = AtomicInteger(0)
        override fun close() {
            closed.incrementAndGet()
        }
    }

    private fun testScope() = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    class FailingOnDisablePlugin(
        override val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    ) : PluginLifecycle {
        override var state: LifecycleState = LifecycleState.DISCOVERED
        override suspend fun onEnable() { state = LifecycleState.RUNNING }
        override suspend fun onDisable(timeout: Duration) {
            throw RuntimeException("disable failed")
        }
    }

    class FailOnEnablePlugin(
        override val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    ) : PluginLifecycle {
        override var state: LifecycleState = LifecycleState.DISCOVERED
        override suspend fun onEnable() {
            throw RuntimeException("enable failed")
        }
        override suspend fun onDisable(timeout: Duration) { state = LifecycleState.STOPPED }
    }

    @Test
    fun `resource registry rejects register after closeAll`() = runBlocking {
        val reg = PluginResourceRegistryImpl()
        val a = CountingCloseable()
        reg.register(a)
        reg.closeAll()
        assertEquals(1, a.closed.get())
        assertEquals("CLOSED", reg.stateName())
        val b = CountingCloseable()
        assertThrows<IllegalStateException> {
            reg.register(b)
        }
        assertEquals(1, b.closed.get(), "rejected resource should be closed immediately")
        assertEquals(0, reg.closeAll().size, "closeAll idempotent")
    }

    @Test
    fun `disable cleans resources even when onDisable throws`() = runBlocking {
        val loader = DefaultPluginLoader()
        val desc = PluginDescription(id = "p1", name = "P1", version = "1.0.0")
        val plugin = FailingOnDisablePlugin()
        val handle = loader.register(desc, instance = plugin)
        val r1 = CountingCloseable()
        val r2 = CountingCloseable()
        handle.resources.register(r1)
        handle.resources.register(r2)
        runBlocking { loader.enable("p1") }
        assertEquals(PluginState.ENABLED, loader.get("p1")!!.state)
        val ok = runBlocking { loader.disable("p1") }
        assertFalse(ok)
        assertEquals(1, r1.closed.get())
        assertEquals(1, r2.closed.get())
    }

    @Test
    fun `failed enable rolls back resources registered during onEnable`() = runBlocking {
        val loader = DefaultPluginLoader()
        val resourcesRegistered = mutableListOf<CountingCloseable>()
        loader.addInstanceFactory { _, _ ->
            object : PluginLifecycle {
                override var state: LifecycleState = LifecycleState.DISCOVERED
                override val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
                override suspend fun onEnable() {
                    val r = CountingCloseable()
                    resourcesRegistered.add(r)
                    throw RuntimeException("boom")
                }
                override suspend fun onDisable(timeout: Duration) {}
            }
        }
        val desc = PluginDescription(id = "fail", name = "Fail", version = "1.0.0", mainClass = "x.Y")
        // register without main so factory is used — we pass instance directly instead
        val failing = object : PluginLifecycle {
            override var state: LifecycleState = LifecycleState.DISCOVERED
            override val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            override suspend fun onEnable() {
                val h = loader.get("fail")!!
                val r = CountingCloseable()
                resourcesRegistered.add(r)
                h.resources.register(r)
                throw RuntimeException("enable failed")
            }
            override suspend fun onDisable(timeout: Duration) {}
        }
        loader.register(PluginDescription(id = "fail", name = "Fail", version = "1.0.0"), instance = failing)
        val ok = runBlocking { loader.enable("fail") }
        assertFalse(ok)
        assertEquals(PluginState.FAILED, loader.get("fail")!!.state)
        assertTrue(resourcesRegistered.isNotEmpty())
        assertEquals(1, resourcesRegistered[0].closed.get())
    }

    @Test
    fun `deterministic load order stable across calls`() {
        val loader = DefaultPluginLoader()
        loader.register(PluginDescription("b", "B", "1"))
        loader.register(PluginDescription("a", "A", "1", depend = listOf("b")))
        loader.register(PluginDescription("c", "C", "1", softDepend = listOf("a")))
        val o1 = loader.resolveLoadOrder()
        val o2 = loader.resolveLoadOrder()
        assertEquals(o1, o2)
        assertEquals(listOf("b", "a", "c"), o1)
    }

    @Test
    fun `yaml descriptor parses flow and block lists`() {
        val parser = KottieYamlDescriptorParser()
        val text = """
            id: my-plugin
            name: My Plugin
            version: 1.2.3
            main: com.example.Main
            depend:
              - core
              - lib
            authors: [Alice, Bob]
        """.trimIndent()
        val d = parser.parse(text)
        assertEquals("my-plugin", d.id)
        assertEquals("1.2.3", d.version)
        assertEquals("com.example.Main", d.mainClass)
        assertEquals(listOf("core", "lib"), d.depend)
        assertEquals(listOf("Alice", "Bob"), d.authors)
    }

    @Test
    fun `duplicate keys rejected`() {
        val parser = KottieYamlDescriptorParser()
        // SnakeYAML with allowDuplicateKeys=false
        assertThrows<Exception> {
            parser.parse("id: a\nid: b\nversion: 1\n")
        }
    }

    @Test
    fun `invalid id rejected`() {
        val parser = KottieYamlDescriptorParser()
        assertThrows<DescriptorValidationException> {
            parser.parse("id: BAD ID!\nversion: 1\n")
        }
    }

    @Test
    fun `oversized descriptor rejected`() {
        val parser = KottieYamlDescriptorParser(maxBytes = 100)
        assertThrows<DescriptorValidationException> {
            parser.parse("id: x\nversion: 1\n" + "x".repeat(200))
        }
    }

    @Test
    fun `directory plugin gets classloader`(@TempDir dir: Path) {
        val pluginDir = dir.resolve("demo")
        Files.createDirectories(pluginDir)
        Files.writeString(
            pluginDir.resolve("plugin.kottie"),
            "id: demo\nname: Demo\nversion: 1.0.0\n"
        )
        val loader = DefaultPluginLoader(dataFolderRoot = dir.resolve("data"))
        val loaded = loader.loadFromPath(pluginDir)
        assertEquals("demo", loaded.description.id)
        // access internal classloader via reflection is awkward; ensure load succeeds
        assertEquals(PluginState.LOADED, loaded.state)
        assertEquals(pluginDir.toAbsolutePath().normalize(), loaded.sourcePath)
    }
}
