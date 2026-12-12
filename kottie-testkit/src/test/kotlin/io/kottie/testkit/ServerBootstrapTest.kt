package io.kottie.testkit

import io.kottie.api.server.ServerBootstrapConfig
import io.kottie.core.server.DefaultServer
import io.kottie.core.server.DefaultServerBootstrap
import io.kottie.server.StandaloneServerEngine
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

class ServerBootstrapTest {

    @TempDir
    lateinit var temp: Path

    @Test
    fun `standalone engine boots server and ticks`() {
        val engine = StandaloneServerEngine()
        val bootstrap = DefaultServerBootstrap(
            engine,
            ServerBootstrapConfig(
                brand = "TestServer",
                maxPlayers = 10,
                tpsTarget = 20,
                dataDirectory = temp,
                autoLoadPlugins = false
            )
        )
        val server = bootstrap.start()
        try {
            assertTrue(server.isRunning)
            assertEquals("TestServer", server.info.name)
            assertTrue(server.worldNames().contains("world"))
            assertNotNull(server.kottie)

            engine.simulateJoin(UUID.randomUUID(), "Steve")
            assertEquals(1, server.onlinePlayerCount)

            val ticks = (server as DefaultServer).ticks
            val seen = AtomicLong(0)
            val handle = ticks.onTick { n -> seen.set(n) }
            var spins = 0
            while (seen.get() < 1 && spins++ < 200) Thread.sleep(25)
            handle.close()
            assertTrue(seen.get() >= 1, "expected at least one tick, got ${seen.get()}")
            assertTrue(server.tps() > 0.0)
        } finally {
            bootstrap.stop("test done")
        }
        assertFalse(server.isRunning, "Server.isRunning should be false after bootstrap.stop")
        assertEquals(0, engine.onlinePlayerCount(), "engine should drop simulated players on stop")
    }

    @Test
    fun `auto loads plugins from directory`() {
        val plugins = temp.resolve("plugins")
        Files.createDirectories(plugins)
        val p = plugins.resolve("demo")
        Files.createDirectories(p)
        Files.writeString(
            p.resolve("plugin.kottie"),
            "id: demo\nname: Demo\nversion: 1.0\n"
        )
        val engine = StandaloneServerEngine()
        val bootstrap = DefaultServerBootstrap(
            engine,
            ServerBootstrapConfig(
                pluginsDirectory = plugins,
                dataDirectory = temp.resolve("data"),
                autoLoadPlugins = true
            )
        )
        val server = bootstrap.start()
        try {
            val plugin = server.kottie.plugins.get("demo")
            assertNotNull(plugin)
            assertEquals(io.kottie.api.plugin.PluginState.ENABLED, plugin!!.state)
        } finally {
            bootstrap.stop()
        }
    }
}
