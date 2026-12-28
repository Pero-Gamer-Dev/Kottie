package io.kottie.testkit

import io.kottie.api.plugin.PluginState
import io.kottie.core.plugin.DefaultPluginLoader
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class FullPluginLoaderTest {

    @TempDir
    lateinit var temp: Path

    @Test
    fun `load from directory with plugin_kottie`() {
        val pluginsDir = temp.resolve("plugins")
        Files.createDirectories(pluginsDir)
        val alpha = pluginsDir.resolve("alpha")
        Files.createDirectories(alpha)
        Files.writeString(
            alpha.resolve("plugin.kottie"),
            """
            id: alpha
            name: Alpha
            version: 1.0.0
            description: Test plugin
            """.trimIndent()
        )
        val beta = pluginsDir.resolve("beta")
        Files.createDirectories(beta)
        Files.writeString(
            beta.resolve("plugin.kottie"),
            """
            id: beta
            name: Beta
            version: 2.0.0
            depend: alpha
            """.trimIndent()
        )

        val dataRoot = temp.resolve("data")
        val loader = DefaultPluginLoader(dataFolderRoot = dataRoot)
        val report = loader.loadFromDirectory(pluginsDir)
        assertEquals(setOf("alpha", "beta"), report.loaded.toSet())
        assertTrue(report.failed.isEmpty())

        assertEquals(listOf("alpha", "beta"), loader.resolveLoadOrder())
        assertEquals(PluginState.LOADED, loader.get("alpha")!!.state)
        assertTrue(Files.isDirectory(dataRoot.resolve("alpha")))
        assertNotNull(loader.get("alpha")!!.sourcePath)
    }

    @Test
    fun `readDescriptorFrom directory`() {
        val dir = temp.resolve("one")
        Files.createDirectories(dir)
        Files.writeString(
            dir.resolve("plugin.yml"),
            """
            name: Shop
            version: 0.1
            main: com.example.ShopPlugin
            author: Demo
            """.trimIndent()
        )
        val loader = DefaultPluginLoader()
        val desc = loader.readDescriptorFrom(dir)
        assertEquals("shop", desc.id)
        assertEquals("Shop", desc.name)
        assertEquals("com.example.ShopPlugin", desc.mainClass)
        assertEquals(listOf("Demo"), desc.authors)
    }

    @Test
    fun `reload requires sourcePath`() = runBlocking {
        val loader = DefaultPluginLoader()
        loader.register(
            io.kottie.api.plugin.PluginDescription("x", "X", "1"),
            instance = null,
            dataFolder = null,
            sourcePath = null
        )
        assertFalse(loader.reload("x"))
    }

    @Test
    fun `loadFromPath then enableAll`() = runBlocking {
        val dir = temp.resolve("solo")
        Files.createDirectories(dir)
        Files.writeString(
            dir.resolve("plugin.kottie"),
            "id: solo\nname: Solo\nversion: 1\n"
        )
        val loader = DefaultPluginLoader(dataFolderRoot = temp.resolve("d"))
        loader.loadFromPath(dir)
        val failed = loader.enableAll()
        assertTrue(failed.isEmpty())
        assertEquals(PluginState.ENABLED, loader.get("solo")!!.state)
        loader.disableAll()
        assertEquals(PluginState.DISABLED, loader.get("solo")!!.state)
        assertTrue(loader.unload("solo"))
        assertNull(loader.get("solo"))
    }
}
