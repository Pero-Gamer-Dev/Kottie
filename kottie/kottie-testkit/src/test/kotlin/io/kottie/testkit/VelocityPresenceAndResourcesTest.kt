package io.kottie.testkit

import io.kottie.adapter.velocity.VelocityPresenceTracker
import io.kottie.adapter.velocity.bridge.VelocityHostBridge
import io.kottie.api.plugin.PluginDescription
import io.kottie.api.plugin.PluginState
import io.kottie.api.proxy.ProxyPlayerSnapshot
import io.kottie.core.plugin.DefaultPluginLoader
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class VelocityPresenceAndResourcesTest {

    @Test
    fun `presence login is idempotent`() {
        val tracker = VelocityPresenceTracker()
        val id = UUID.randomUUID()
        tracker.onLogin(id, "Alex", "lobby")
        tracker.onLogin(id, "Alex", "lobby")
        assertEquals(1, tracker.proxyService.playerCount())
        tracker.onServerSwitch(id, "game")
        assertEquals("game", tracker.proxyService.getPlayer(id)?.currentServer)
        tracker.onDisconnect(id)
        tracker.onDisconnect(id)
        assertEquals(0, tracker.proxyService.playerCount())
    }

    @Test
    fun `reconcile drops missing players`() {
        val tracker = VelocityPresenceTracker()
        val a = UUID.randomUUID()
        val b = UUID.randomUUID()
        tracker.onLogin(a, "A", "lobby")
        tracker.onLogin(b, "B", "lobby")
        tracker.reconcilePlayers(
            listOf(ProxyPlayerSnapshot(a, "A", "skyblock"))
        )
        assertEquals(1, tracker.proxyService.playerCount())
        assertEquals("skyblock", tracker.proxyService.getPlayer(a)?.currentServer)
        assertNull(tracker.proxyService.getPlayer(b))
    }

    @Test
    fun `host bridge startRuntimeWithProxy`() {
        val exec = Executors.newSingleThreadExecutor { r ->
            Thread(r, "velocity-main").apply { isDaemon = true }
        }
        try {
            val bridge = VelocityHostBridge.create(
                proxyExecutor = exec,
                isProxyThread = { Thread.currentThread().name == "velocity-main" }
            )
            bridge.onLogin(UUID.randomUUID(), "Steve", "lobby")
            assertEquals(1, bridge.proxyService.playerCount())
            val runtime = bridge.startRuntimeWithProxy()
            try {
                assertSame(bridge.proxyService, runtime.proxy)
            } finally {
                runBlocking {
                    runtime.onDisable(java.time.Duration.ofSeconds(2))
                }
            }
        } finally {
            exec.shutdownNow()
        }
    }

    @Test
    fun `plugin resources closed on disable`() = runBlocking {
        val loader = DefaultPluginLoader()
        val closed = AtomicInteger(0)
        loader.register(PluginDescription("demo", "Demo", "1"))
        val handle = loader.get("demo")!!
        handle.resources.register(AutoCloseable { closed.incrementAndGet() })
        handle.resources.register(AutoCloseable { closed.incrementAndGet() })
        assertTrue(loader.enable("demo"))
        assertTrue(loader.disable("demo"))
        assertEquals(PluginState.DISABLED, loader.get("demo")!!.state)
        assertEquals(2, closed.get())
    }
}
