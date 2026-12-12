package io.kottie.core.proxy

import io.kottie.api.proxy.ProxyPlayerSnapshot
import io.kottie.api.proxy.ProxyPresenceSink
import io.kottie.api.proxy.ProxyService
import io.kottie.api.proxy.RegisteredServerSnapshot
import io.kottie.api.proxy.TransferResult
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * In-memory proxy directory for tests and hosts that push presence updates.
 */
class InMemoryProxyService : ProxyService, ProxyPresenceSink {

    private val players = ConcurrentHashMap<UUID, ProxyPlayerSnapshot>()
    private val servers = ConcurrentHashMap<String, RegisteredServerSnapshot>()
    private val transferLog = CopyOnWriteArrayList<Pair<UUID, String>>()
    private val kicks = CopyOnWriteArrayList<Pair<UUID, String>>()
    private val broadcasts = CopyOnWriteArrayList<String>()

    /** Optional host hook for real transfers. */
    @Volatile
    var transferHandler: ((UUID, String) -> TransferResult)? = null

    @Volatile
    var disconnectHandler: ((UUID, String) -> Boolean)? = null

    val transfers: List<Pair<UUID, String>> get() = transferLog.toList()
    val disconnects: List<Pair<UUID, String>> get() = kicks.toList()
    val broadcastMessages: List<String> get() = broadcasts.toList()

    override fun players(): Collection<ProxyPlayerSnapshot> = players.values.toList()

    override fun getPlayer(id: UUID): ProxyPlayerSnapshot? = players[id]

    override fun getPlayerByName(name: String): ProxyPlayerSnapshot? =
        players.values.find { it.username.equals(name, ignoreCase = true) }

    override fun playerCount(): Int = players.size

    override fun servers(): Collection<RegisteredServerSnapshot> = servers.values.toList()

    override fun getServer(name: String): RegisteredServerSnapshot? =
        servers[name.lowercase()] ?: servers[name]

    override fun transfer(playerId: UUID, serverName: String): TransferResult {
        if (!players.containsKey(playerId)) return TransferResult.PLAYER_OFFLINE
        val server = getServer(serverName) ?: return TransferResult.SERVER_UNKNOWN
        if (!server.online) return TransferResult.SERVER_OFFLINE
        val handler = transferHandler
        if (handler != null) {
            val result = handler(playerId, server.name)
            if (result == TransferResult.ACCEPTED) {
                playerServerChanged(playerId, server.name)
                transferLog.add(playerId to server.name)
            }
            return result
        }
        playerServerChanged(playerId, server.name)
        transferLog.add(playerId to server.name)
        return TransferResult.ACCEPTED
    }

    override fun broadcast(message: String) {
        broadcasts.add(message)
    }

    override fun disconnect(playerId: UUID, reason: String): Boolean {
        val handler = disconnectHandler
        if (handler != null) {
            val ok = handler(playerId, reason)
            if (ok) {
                kicks.add(playerId to reason)
                players.remove(playerId)
            }
            return ok
        }
        if (!players.containsKey(playerId)) return false
        kicks.add(playerId to reason)
        players.remove(playerId)
        return true
    }

    override fun playerConnected(player: ProxyPlayerSnapshot) {
        players[player.uniqueId] = player
    }

    override fun playerDisconnected(playerId: UUID) {
        players.remove(playerId)
    }

    override fun playerServerChanged(playerId: UUID, serverName: String?) {
        val current = players[playerId] ?: return
        players[playerId] = current.copy(currentServer = serverName)
    }

    override fun serverUpdated(server: RegisteredServerSnapshot) {
        servers[server.name.lowercase()] = server
        servers[server.name] = server
    }

    override fun serverRemoved(serverName: String) {
        servers.remove(serverName)
        servers.remove(serverName.lowercase())
    }
}
