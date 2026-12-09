package io.kottie.adapter.paper

import io.kottie.api.inventory.InventorySnapshot
import io.kottie.api.player.PlayerView
import io.kottie.api.world.LocationSnapshot
import io.kottie.api.world.WorldView
import io.kottie.core.runtime.KottieRuntimeBuilder
import io.kottie.core.runtime.RuntimeMode
import java.util.UUID

/**
 * Bundles host-backed Paper services for injection into [KottieRuntimeBuilder].
 */
data class PaperHostServices(
    val players: PaperPlayerService,
    val worlds: PaperWorldService,
    val inventories: PaperInventoryService
) {
    fun applyTo(builder: KottieRuntimeBuilder): KottieRuntimeBuilder =
        builder
            .mode(RuntimeMode.PAPER)
            .service(players)
            .service(worlds)
            .service(inventories)
}

/**
 * Factory for lambda-based Paper host services (call from plugin main with Bukkit).
 */
object PaperHostServicesFactory {
    fun create(
        listOnlinePlayers: () -> Collection<PlayerView>,
        playerById: (UUID) -> PlayerView?,
        playerByName: (String) -> PlayerView?,
        teleport: (UUID, LocationSnapshot) -> Boolean,
        listWorlds: () -> Collection<WorldView>,
        worldByName: (String) -> WorldView?,
        worldByUid: (UUID) -> WorldView?,
        defaultWorldName: () -> String? = { listWorlds().firstOrNull()?.name },
        inventorySnapshot: (UUID) -> InventorySnapshot?,
        applyInventory: (UUID, InventorySnapshot) -> Boolean
    ): PaperHostServices = PaperHostServices(
        players = PaperPlayerService(
            listOnline = listOnlinePlayers,
            findById = playerById,
            findByName = playerByName,
            doTeleport = teleport
        ),
        worlds = PaperWorldService(
            listWorlds = listWorlds,
            findByName = worldByName,
            findByUid = worldByUid,
            defaultWorldName = defaultWorldName
        ),
        inventories = PaperInventoryService(
            snapshotOf = inventorySnapshot,
            applyTo = applyInventory
        )
    )
}
