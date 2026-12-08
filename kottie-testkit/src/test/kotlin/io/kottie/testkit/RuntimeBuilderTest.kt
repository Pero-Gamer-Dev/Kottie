package io.kottie.testkit

import io.kottie.api.messaging.RecordingMessenger
import io.kottie.api.player.PlayerService
import io.kottie.api.player.PlayerView
import io.kottie.api.service.CapabilityState
import io.kottie.api.service.KottieCapability
import io.kottie.api.world.LocationSnapshot
import io.kottie.core.KottieRuntime
import io.kottie.core.player.InMemoryPlayerService
import io.kottie.core.runtime.RuntimeMode
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID

class RuntimeBuilderTest {

    @Test
    fun `builder injects custom player service`() {
        val custom = InMemoryPlayerService()
        val id = UUID.randomUUID()
        custom.update(
            io.kottie.core.player.MutablePlayerView(
                uniqueId = id,
                name = "Injected",
                location = LocationSnapshot("world", 0.0, 64.0, 0.0)
            )
        )
        val runtime = KottieRuntime.builder()
            .mode(RuntimeMode.PAPER)
            .service(custom)
            .start()
        try {
            assertEquals("Injected", runtime.players.get(id)?.name)
            assertEquals(
                CapabilityState.AVAILABLE,
                runtime.capabilities.status(KottieCapability.PLAYERS).state
            )
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }

    @Test
    fun `standalone mode leaves worlds unavailable until injected`() {
        val runtime = KottieRuntime.builder()
            .mode(RuntimeMode.STANDALONE)
            .start()
        try {
            assertEquals(
                CapabilityState.UNAVAILABLE,
                runtime.capabilities.status(KottieCapability.WORLDS).state
            )
            assertTrue(runtime.capabilities.isAvailable(KottieCapability.ECS))
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }

    @Test
    fun `resource registry closes all`() = runBlocking {
        val reg = io.kottie.core.plugin.PluginResourceRegistryImpl()
        var closed = 0
        reg.register(AutoCloseable { closed++ })
        reg.register(AutoCloseable { closed++ })
        val errors = reg.closeAll()
        assertTrue(errors.isEmpty())
        assertEquals(2, closed)
        assertTrue(reg.closeAll().isEmpty()) // idempotent clear
    }
}
