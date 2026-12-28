package io.kottie.adapter.paper

import io.kottie.api.player.GameMode
import io.kottie.api.player.PlayerService
import io.kottie.api.player.PlayerView
import io.kottie.api.world.LocationSnapshot
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Host-backed [PlayerService]. Host supplies lookups via lambdas (no Bukkit types).
 */
class PaperPlayerService(
    private val listOnline: () -> Collection<PlayerView>,
    private val findById: (UUID) -> PlayerView?,
    private val findByName: (String) -> PlayerView?,
    private val doTeleport: (UUID, LocationSnapshot) -> Boolean
) : PlayerService {

    private val cache = ConcurrentHashMap<UUID, PlayerView>()

    override fun onlinePlayers(): Collection<PlayerView> {
        val live = listOnline()
        cache.clear()
        live.forEach { cache[it.uniqueId] = it }
        return live
    }

    override fun get(uniqueId: UUID): PlayerView? =
        findById(uniqueId)?.also { cache[uniqueId] = it } ?: cache[uniqueId]

    override fun getByName(name: String): PlayerView? =
        findByName(name)?.also { cache[it.uniqueId] = it }

    override fun count(): Int = onlinePlayers().size

    override fun teleport(playerId: UUID, location: LocationSnapshot): Boolean =
        doTeleport(playerId, location)

    override fun update(view: PlayerView) {
        cache[view.uniqueId] = view
    }

    override fun remove(playerId: UUID) {
        cache.remove(playerId)
    }
}

/**
 * Snapshot view for host mapping.
 */
data class HostPlayerView(
    override val uniqueId: UUID,
    override val name: String,
    override val displayName: String = name,
    override val location: LocationSnapshot,
    override val health: Double = 20.0,
    override val maxHealth: Double = 20.0,
    override val level: Int = 0,
    override val gameMode: GameMode = GameMode.SURVIVAL,
    override val isOnline: Boolean = true
) : PlayerView
