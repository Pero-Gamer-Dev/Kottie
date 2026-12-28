package io.kottie.adapter.paper.bridge

import io.kottie.adapter.paper.PaperServerAdapter
import io.kottie.adapter.paper.PaperServerScheduler
import io.kottie.adapter.paper.PluginChannelPacketBridge
import io.kottie.api.host.ComponentMessenger
import io.kottie.api.host.HostBridgeBundle
import io.kottie.api.host.HostBridges
import io.kottie.api.messaging.Messenger
import io.kottie.api.messaging.RecordingMessenger
import io.kottie.api.permission.PermissionService
import io.kottie.api.player.PlayerService
import io.kottie.api.scheduler.RegionScheduler
import io.kottie.api.scheduler.ServerScheduler
import io.kottie.api.text.TextComponent
import io.kottie.api.world.WorldService
import io.kottie.core.KottieRuntime
import io.kottie.core.runtime.KottieRuntimeBuilder
import io.kottie.core.runtime.RuntimeMode
import io.kottie.adapter.paper.PaperHostServices
import io.kottie.core.scheduler.FallbackRegionScheduler
import java.util.UUID
import java.util.concurrent.Executor

/**
 * Production wiring helpers for a Paper/Folia host plugin.
 *
 * No Bukkit types appear in signatures — pass lambdas from your plugin main.
 *
 * ```kotlin
 * val bridge = PaperHostBridge.create(
 *   mainThreadExecutor = { Bukkit.getScheduler().runTask(plugin, it) },
 *   isPrimaryThread = { Bukkit.isPrimaryThread() },
 *   sendMessage = { id, msg -> Bukkit.getPlayer(id)?.sendMessage(msg) },
 *   broadcast = { msg -> Bukkit.broadcastMessage(msg) },
 *   hasPermission = { id, perm -> Bukkit.getPlayer(id)?.hasPermission(perm) == true },
 * )
 * val runtime = bridge.startRuntime()
 * // bridge.packetBridge for plugin channels
 * ```
 */
class PaperHostBridge private constructor(
    val adapter: PaperServerAdapter,
    val scheduler: ServerScheduler,
    val regions: RegionScheduler,
    val messenger: Messenger,
    val permissions: PermissionService,
    val componentMessenger: ComponentMessenger,
    val packetBridge: PluginChannelPacketBridge,
    val bundle: HostBridgeBundle
) {
    /**
     * Start runtime in PAPER mode with host messenger/permissions/regions injected (K301-22, K301-24).
     */
    fun startRuntime(): KottieRuntime {
        val builder = KottieRuntimeBuilder()
            .adapter(adapter)
            .mode(RuntimeMode.PAPER)
            .service(messenger)
            .service(permissions)
        builder.regions = regions
        return builder.start()
    }

    /**
     * Start with host-backed players/worlds/inventories plus bridge services injected.
     */
    fun startRuntime(hostServices: PaperHostServices): KottieRuntime {
        val builder = KottieRuntimeBuilder()
            .adapter(adapter)
            .mode(RuntimeMode.PAPER)
            .service(hostServices.players)
            .service(hostServices.worlds)
            .service(hostServices.inventories)
            .service(messenger)
            .service(permissions)
        builder.regions = regions
        return builder.start()
    }

    companion object {
        fun create(
            mainThreadExecutor: Executor,
            isPrimaryThread: () -> Boolean,
            sendMessage: (UUID, String) -> Unit = { _, _ -> },
            broadcast: (String) -> Unit = {},
            sendActionBar: (UUID, String) -> Unit = { id, msg -> sendMessage(id, msg) },
            hasPermission: (UUID, String) -> Boolean = { _, _ -> false },
            hasPermissionByName: (String, String) -> Boolean = { _, _ -> false },
            supportedVersions: Set<String> = PaperServerAdapter.DEFAULT_VERSIONS
        ): PaperHostBridge {
            val scheduler = PaperServerScheduler(mainThreadExecutor, isPrimaryThread)
            val adapter = PaperServerAdapter(
                schedulerImpl = scheduler,
                supportedVersions = supportedVersions,
                liveServerDetected = true
            )
            val messenger = object : Messenger {
                override fun send(playerId: UUID, message: String) = sendMessage(playerId, message)
                override fun broadcast(message: String) = broadcast(message)
                override fun sendActionBar(playerId: UUID, message: String) =
                    sendActionBar(playerId, message)
            }
            val componentMessenger = HostBridges.componentMessengerFrom(messenger)
            val permissions = object : PermissionService {
                override fun has(playerId: UUID, permission: String) =
                    hasPermission(playerId, permission)
                override fun has(senderName: String, permission: String) =
                    hasPermissionByName(senderName, permission)
            }
            val regions = FallbackRegionScheduler(scheduler)
            val packetBridge = PluginChannelPacketBridge()
            val bundle = HostBridgeBundle(
                scheduler = scheduler,
                regions = regions,
                permissions = permissions,
                messenger = messenger,
                componentMessenger = componentMessenger
            )
            return PaperHostBridge(
                adapter, scheduler, regions, messenger, permissions,
                componentMessenger, packetBridge, bundle
            )
        }
    }
}

/**
 * Recording component messenger for tests.
 */
class RecordingComponentMessenger(
    private val plain: RecordingMessenger = RecordingMessenger()
) : ComponentMessenger, Messenger by plain {
    data class ComponentMsg(val playerId: UUID?, val component: TextComponent)
    private val _components = java.util.concurrent.CopyOnWriteArrayList<ComponentMsg>()
    val components: List<ComponentMsg> get() = _components.toList()
    val plainMessages get() = plain.messages

    override fun send(playerId: UUID, component: TextComponent) {
        _components.add(ComponentMsg(playerId, component))
        plain.send(playerId, component.plain())
    }

    override fun broadcast(component: TextComponent) {
        _components.add(ComponentMsg(null, component))
        plain.broadcast(component.plain())
    }

    override fun sendActionBar(playerId: UUID, component: TextComponent) {
        _components.add(ComponentMsg(playerId, component))
        plain.sendActionBar(playerId, component.plain())
    }
}
