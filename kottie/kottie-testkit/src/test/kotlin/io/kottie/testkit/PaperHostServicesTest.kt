package io.kottie.testkit

import io.kottie.adapter.paper.HostPlayerView
import io.kottie.adapter.paper.HostWorldView
import io.kottie.adapter.paper.PaperHostServicesFactory
import io.kottie.adapter.paper.bridge.PaperHostBridge
import io.kottie.api.inventory.InventorySnapshot
import io.kottie.api.inventory.ItemStackSnapshot
import io.kottie.api.inventory.ItemType
import io.kottie.api.service.CapabilityState
import io.kottie.api.service.KottieCapability
import io.kottie.api.world.LocationSnapshot
import io.kottie.api.world.WorldEnvironment
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class PaperHostServicesTest {

    @Test
    fun `host services inject and mark capabilities available`() {
        val playerId = UUID.randomUUID()
        val worldUid = UUID.randomUUID()
        val world = HostWorldView(
            name = "world",
            uid = worldUid,
            environment = WorldEnvironment.OVERWORLD,
            spawn = LocationSnapshot("world", 0.0, 64.0, 0.0)
        )
        val player = HostPlayerView(
            uniqueId = playerId,
            name = "Steve",
            location = world.spawn
        )
        val contents = MutableList<ItemStackSnapshot?>(36) { null }
        contents[0] = ItemStackSnapshot(ItemType("minecraft:stone"), 1)
        val inv = InventorySnapshot(
            title = "inv",
            size = 36,
            contents = contents
        )
        val teleported = AtomicReference<LocationSnapshot?>(null)
        val services = PaperHostServicesFactory.create(
            listOnlinePlayers = { listOf(player) },
            playerById = { if (it == playerId) player else null },
            playerByName = { if (it.equals("Steve", true)) player else null },
            teleport = { id, loc -> if (id == playerId) { teleported.set(loc); true } else false },
            listWorlds = { listOf(world) },
            worldByName = { if (it == "world") world else null },
            worldByUid = { if (it == worldUid) world else null },
            inventorySnapshot = { if (it == playerId) inv else null },
            applyInventory = { id, snap -> id == playerId && snap.size == 36 }
        )

        assertEquals(1, services.players.count())
        assertEquals("Steve", services.players.get(playerId)?.name)
        assertEquals("world", services.worlds.defaultWorld()?.name)
        assertEquals("minecraft:stone", services.inventories.snapshotPlayerInventory(playerId)?.get(0)?.type?.id)

        val dest = LocationSnapshot("world", 10.0, 70.0, 10.0)
        assertTrue(services.players.teleport(playerId, dest))
        assertEquals(10.0, teleported.get()?.x)

        val exec = Executors.newSingleThreadExecutor { r ->
            Thread(r, "paper-main").apply { isDaemon = true }
        }
        try {
            val bridge = PaperHostBridge.create(
                mainThreadExecutor = exec,
                isPrimaryThread = { Thread.currentThread().name == "paper-main" }
            )
            val runtime = bridge.startRuntime(services)
            try {
                assertEquals(
                    CapabilityState.AVAILABLE,
                    runtime.capabilities.status(KottieCapability.PLAYERS).state
                )
                assertEquals(
                    CapabilityState.AVAILABLE,
                    runtime.capabilities.status(KottieCapability.WORLDS).state
                )
                assertEquals(
                    CapabilityState.AVAILABLE,
                    runtime.capabilities.status(KottieCapability.INVENTORIES).state
                )
                assertEquals("Steve", runtime.players.get(playerId)?.name)
            } finally {
                runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
            }
        } finally {
            exec.shutdownNow()
        }
    }
}
