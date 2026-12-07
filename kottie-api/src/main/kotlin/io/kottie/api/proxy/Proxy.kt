package io.kottie.api.proxy

import java.util.UUID

/**
 * Snapshot of a backend server registered on a proxy (Velocity/Bungee-style).
 * Not a live RegisteredServer reference.
 */
data class RegisteredServerSnapshot(
    val name: String,
    val address: String? = null,
    val port: Int? = null,
    val playerCount: Int = 0,
    val online: Boolean = true
)

/**
 * Proxy-side view of a connected player.
 */
data class ProxyPlayerSnapshot(
    val uniqueId: UUID,
    val username: String,
    val currentServer: String? = null,
    val clientAddress: String? = null,
    val protocolVersion: Int? = null
)

/**
 * Result of a server transfer attempt.
 */
enum class TransferResult {
    ACCEPTED,
    PLAYER_OFFLINE,
    SERVER_UNKNOWN,
    SERVER_OFFLINE,
    REJECTED,
    FAILED
}

/**
 * Platform-neutral proxy control plane. Hosts map to Velocity ProxyServer.
 */
interface ProxyService {
    fun players(): Collection<ProxyPlayerSnapshot>
    fun getPlayer(id: UUID): ProxyPlayerSnapshot?
    fun getPlayerByName(name: String): ProxyPlayerSnapshot?
    fun playerCount(): Int

    fun servers(): Collection<RegisteredServerSnapshot>
    fun getServer(name: String): RegisteredServerSnapshot?

    /**
     * Request transfer of [playerId] to backend [serverName].
     * Host performs the actual connection attempt on the proxy thread.
     */
    fun transfer(playerId: UUID, serverName: String): TransferResult

    /**
     * Broadcast a plain message to all proxy players (legacy/string).
     */
    fun broadcast(message: String)

    /**
     * Kick a player with a reason string.
     */
    fun disconnect(playerId: UUID, reason: String): Boolean
}

/**
 * Callbacks the host must invoke so [InMemoryProxyService] stays accurate,
 * or implement [ProxyService] directly against Velocity.
 */
interface ProxyPresenceSink {
    fun playerConnected(player: ProxyPlayerSnapshot)
    fun playerDisconnected(playerId: UUID)
    fun playerServerChanged(playerId: UUID, serverName: String?)
    fun serverUpdated(server: RegisteredServerSnapshot)
    fun serverRemoved(serverName: String)
}
