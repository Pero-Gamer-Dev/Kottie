package io.kottie.testkit

import io.kottie.adapter.velocity.bridge.VelocityHostBridge
import io.kottie.api.proxy.ProxyPlayerSnapshot
import io.kottie.api.proxy.RegisteredServerSnapshot
import io.kottie.api.proxy.TransferResult
import io.kottie.core.KottieRuntime
import io.kottie.core.proxy.InMemoryProxyService
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class VelocityProxyTest {

    @Test
    fun `proxy service transfer and presence`() {
        val proxy = InMemoryProxyService()
        val lobby = RegisteredServerSnapshot("lobby", "127.0.0.1", 25565, 0, true)
        val game = RegisteredServerSnapshot("game", "127.0.0.1", 25566, 0, true)
        proxy.serverUpdated(lobby)
        proxy.serverUpdated(game)

        val id = UUID.randomUUID()
        proxy.playerConnected(ProxyPlayerSnapshot(id, "Steve", currentServer = "lobby"))
        assertEquals(1, proxy.playerCount())
        assertEquals(TransferResult.ACCEPTED, proxy.transfer(id, "game"))
        assertEquals("game", proxy.getPlayer(id)?.currentServer)
        assertEquals(TransferResult.SERVER_UNKNOWN, proxy.transfer(id, "missing"))
        assertTrue(proxy.disconnect(id, "bye"))
        assertEquals(0, proxy.playerCount())
    }

    @Test
    fun `velocity host bridge starts runtime`() {
        val exec = Executors.newSingleThreadExecutor { r ->
            Thread(r, "velocity-main").apply { isDaemon = true }
        }
        try {
            val transferred = AtomicReference<String?>(null)
            val bridge = VelocityHostBridge.create(
                proxyExecutor = exec,
                isProxyThread = { Thread.currentThread().name == "velocity-main" },
                transfer = { _, server ->
                    transferred.set(server)
                    TransferResult.ACCEPTED
                }
            )
            bridge.updateServer(RegisteredServerSnapshot("lobby", online = true))
            bridge.updateServer(RegisteredServerSnapshot("skyblock", online = true))
            val id = UUID.randomUUID()
            bridge.onLogin(id, "Alex", "lobby")
            assertEquals(1, bridge.proxyService.playerCount())

            val result = bridge.proxyService.transfer(id, "skyblock")
            assertEquals(TransferResult.ACCEPTED, result)
            assertEquals("skyblock", transferred.get())

            val runtime = bridge.startRuntime()
            try {
                assertEquals("velocity", bridge.adapter.serverName)
                assertNotNull(bridge.packetBridge)
                val eventBridge = bridge.adapter.attachEventBridge(
                    runtime.eventBus, runtime.entityStore, runtime.scope
                )
                eventBridge.onPlayerLogin(id, "Alex")
            } finally {
                runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
            }
        } finally {
            exec.shutdownNow()
        }
    }

    @Test
    fun `runtime exposes proxy service`() {
        val runtime = KottieRuntime.start()
        try {
            assertNotNull(runtime.proxy)
            assertEquals(0, runtime.proxy.playerCount())
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }
}
