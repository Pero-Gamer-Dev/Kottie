package io.kottie.adapter.velocity.bridge

import io.kottie.adapter.velocity.VelocityServerAdapter
import io.kottie.adapter.velocity.VelocityServerScheduler
import io.kottie.api.messaging.Messenger
import io.kottie.api.proxy.ProxyPlayerSnapshot
import io.kottie.api.proxy.ProxyService
import io.kottie.api.proxy.RegisteredServerSnapshot
import io.kottie.api.proxy.TransferResult
import io.kottie.api.scheduler.ServerScheduler
import io.kottie.core.KottieRuntime
import io.kottie.core.proxy.InMemoryProxyService
import io.kottie.packets.PluginChannelPacketBridge
import java.util.UUID
import java.util.concurrent.Executor

/**
 * Production wiring for a Velocity proxy plugin.
 * No Velocity API types in signatures — pass lambdas from the proxy plugin main.
 */
class VelocityHostBridge private constructor(
    val adapter: VelocityServerAdapter,
    val scheduler: ServerScheduler,
    val proxy: InMemoryProxyService,
    val messenger: Messenger,
    val packetBridge: PluginChannelPacketBridge
) {
    val proxyService: ProxyService get() = proxy

    fun startRuntime(): KottieRuntime = KottieRuntime.start(adapter)

    fun onLogin(playerId: UUID, username: String, serverName: String? = null) {
        proxy.playerConnected(
            ProxyPlayerSnapshot(
                uniqueId = playerId,
                username = username,
                currentServer = serverName
            )
        )
    }

    fun onDisconnect(playerId: UUID) {
        proxy.playerDisconnected(playerId)
    }

    fun onServerSwitch(playerId: UUID, serverName: String?) {
        proxy.playerServerChanged(playerId, serverName)
    }

    fun updateServer(snapshot: RegisteredServerSnapshot) {
        proxy.serverUpdated(snapshot)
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
            val proxy = InMemoryProxyService().apply {
                transferHandler = transfer
                disconnectHandler = disconnect
            }
            val messenger = object : Messenger {
                override fun send(playerId: UUID, message: String) = sendMessage(playerId, message)
                override fun broadcast(message: String) {
                    broadcast(message)
                    proxy.broadcast(message)
                }
                override fun sendActionBar(playerId: UUID, message: String) =
                    sendMessage(playerId, message)
            }
            val packetBridge = PluginChannelPacketBridge()
            return VelocityHostBridge(adapter, scheduler, proxy, messenger, packetBridge)
        }
    }
}
