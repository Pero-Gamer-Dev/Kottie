package io.kottie.adapter.velocity.bridge

import io.kottie.adapter.velocity.VelocityPresenceTracker
import io.kottie.adapter.velocity.VelocityServerAdapter
import io.kottie.adapter.velocity.VelocityServerScheduler
import io.kottie.api.messaging.Messenger
import io.kottie.api.proxy.ProxyPlayerSnapshot
import io.kottie.api.proxy.ProxyService
import io.kottie.api.proxy.RegisteredServerSnapshot
import io.kottie.api.proxy.TransferResult
import io.kottie.api.scheduler.ServerScheduler
import io.kottie.core.KottieRuntime
import io.kottie.core.runtime.KottieRuntimeBuilder
import io.kottie.core.runtime.RuntimeMode
import io.kottie.packets.PluginChannelPacketBridge
import java.util.UUID
import java.util.concurrent.Executor

/**
 * Production wiring for a Velocity proxy plugin.
 * Presence is tracked via [VelocityPresenceTracker] (idempotent + reconcile).
 */
class VelocityHostBridge private constructor(
    val adapter: VelocityServerAdapter,
    val scheduler: ServerScheduler,
    val presence: VelocityPresenceTracker,
    val messenger: Messenger,
    val packetBridge: PluginChannelPacketBridge
) {
    val proxyService: ProxyService get() = presence.proxyService

    /**
     * Start in VELOCITY mode with messenger injected (K301-23, K301-24).
     */
    fun startRuntime(): KottieRuntime =
        KottieRuntimeBuilder()
            .adapter(adapter)
            .mode(RuntimeMode.VELOCITY)
            .service(messenger)
            .start()

    fun startRuntimeWithProxy(): KottieRuntime =
        KottieRuntimeBuilder()
            .adapter(adapter)
            .mode(RuntimeMode.VELOCITY)
            .service(presence.proxyService)
            .service(messenger)
            .start()

    fun onLogin(playerId: UUID, username: String, serverName: String? = null) {
        presence.onLogin(playerId, username, serverName)
    }

    fun onDisconnect(playerId: UUID) {
        presence.onDisconnect(playerId)
    }

    fun onServerSwitch(playerId: UUID, serverName: String?) {
        presence.onServerSwitch(playerId, serverName)
    }

    fun updateServer(snapshot: RegisteredServerSnapshot) {
        presence.updateServer(snapshot)
    }

    fun removeServer(name: String) {
        presence.removeServer(name)
    }

    /** Host: pass currently connected players after plugin enable. */
    fun reconcile(online: Collection<ProxyPlayerSnapshot>) {
        presence.reconcilePlayers(online)
    }

    companion object {
        fun create(
            proxyExecutor: Executor,
            isProxyThread: () -> Boolean,
            transfer: ((UUID, String) -> TransferResult)? = null,
            disconnect: ((UUID, String) -> Boolean)? = null,
            sendMessage: (UUID, String) -> Unit = { _, _ -> },
            broadcast: (String) -> Unit = {},
            supportedVersions: Set<String> = VelocityServerAdapter.DEFAULT_VERSIONS
        ): VelocityHostBridge {
            val scheduler = VelocityServerScheduler(proxyExecutor, isProxyThread)
            val adapter = VelocityServerAdapter(
                schedulerImpl = scheduler,
                supportedVersions = supportedVersions,
                liveProxyDetected = true
            )
            val presence = VelocityPresenceTracker()
            presence.memory.transferHandler = transfer
            presence.memory.disconnectHandler = disconnect
            val messenger = object : Messenger {
                override fun send(playerId: UUID, message: String) = sendMessage(playerId, message)
                override fun broadcast(message: String) {
                    broadcast(message)
                    presence.memory.broadcast(message)
                }
                override fun sendActionBar(playerId: UUID, message: String) =
                    sendMessage(playerId, message)
            }
            return VelocityHostBridge(
                adapter, scheduler, presence, messenger, PluginChannelPacketBridge()
            )
        }
    }
}
