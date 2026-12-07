package io.kottie.api.host

import io.kottie.api.messaging.Messenger
import io.kottie.api.permission.PermissionService
import io.kottie.api.player.PlayerService
import io.kottie.api.player.PlayerView
import io.kottie.api.scheduler.RegionScheduler
import io.kottie.api.scheduler.ServerScheduler
import io.kottie.api.text.TextComponent
import io.kottie.api.world.LocationSnapshot
import io.kottie.api.world.WorldService
import java.util.UUID

/**
 * Production host bridges. Implement these on Paper/Folia/Velocity using
 * native APIs; Kottie remains free of compile-time Paper/Adventure deps.
 */

/**
 * Rich messaging beyond plain strings.
 */
interface ComponentMessenger : Messenger {
    fun send(playerId: UUID, component: TextComponent)
    fun broadcast(component: TextComponent)
    fun sendActionBar(playerId: UUID, component: TextComponent)
}

/**
 * Aggregates the host hooks a production Paper plugin typically wires once.
 */
data class HostBridgeBundle(
    val scheduler: ServerScheduler,
    val regions: RegionScheduler? = null,
    val players: PlayerService? = null,
    val worlds: WorldService? = null,
    val permissions: PermissionService? = null,
    val messenger: Messenger? = null,
    val componentMessenger: ComponentMessenger? = null,
    /**
     * Called when Kottie requests a teleport; host runs on the correct thread/region.
     */
    val teleportHandler: ((UUID, LocationSnapshot) -> Boolean)? = null,
    /**
     * Optional: resolve a live player name for logging.
     */
    val playerNameLookup: ((UUID) -> String?)? = null
)

/**
 * Factory helpers for hosts.
 */
object HostBridges {
    /**
     * Wraps a plain [Messenger] so component sends fall back to legacy/plain text.
     */
    fun componentMessengerFrom(plain: Messenger): ComponentMessenger =
        object : ComponentMessenger, Messenger by plain {
            override fun send(playerId: UUID, component: TextComponent) {
                plain.send(playerId, component.plain())
            }
            override fun broadcast(component: TextComponent) {
                plain.broadcast(component.plain())
            }
            override fun sendActionBar(playerId: UUID, component: TextComponent) {
                plain.sendActionBar(playerId, component.plain())
            }
        }
}
