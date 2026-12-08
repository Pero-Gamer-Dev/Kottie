package io.kottie.adapter.paper

import io.kottie.api.world.LocationSnapshot
import io.kottie.api.world.WorldEnvironment
import io.kottie.api.world.WorldService
import io.kottie.api.world.WorldView
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Host-backed [WorldService]. Host supplies world listings via lambdas (no Bukkit types).
 */
class PaperWorldService(
    private val listWorlds: () -> Collection<WorldView>,
    private val findByName: (String) -> WorldView?,
    private val findByUid: (UUID) -> WorldView?,
    private val defaultWorldName: () -> String? = { listWorlds().firstOrNull()?.name }
) : WorldService {

    private val cacheByName = ConcurrentHashMap<String, WorldView>()
    private val cacheByUid = ConcurrentHashMap<UUID, WorldView>()

    private fun remember(world: WorldView) {
        cacheByName[world.name.lowercase()] = world
        cacheByUid[world.uid] = world
    }

    override fun worlds(): Collection<WorldView> {
        val live = listWorlds()
        cacheByName.clear()
        cacheByUid.clear()
        live.forEach { remember(it) }
        return live
    }

    override fun get(name: String): WorldView? =
        findByName(name)?.also { remember(it) }
            ?: cacheByName[name.lowercase()]

    override fun getByUid(uid: UUID): WorldView? =
        findByUid(uid)?.also { remember(it) }
            ?: cacheByUid[uid]

    override fun defaultWorld(): WorldView? =
        defaultWorldName()?.let { get(it) } ?: worlds().firstOrNull()
}

data class HostWorldView(
    override val name: String,
    override val uid: UUID = UUID.randomUUID(),
    override val environment: WorldEnvironment = WorldEnvironment.OVERWORLD,
    override val playerCount: Int = 0,
    override val spawn: LocationSnapshot = LocationSnapshot(name, 0.0, 64.0, 0.0)
) : WorldView
