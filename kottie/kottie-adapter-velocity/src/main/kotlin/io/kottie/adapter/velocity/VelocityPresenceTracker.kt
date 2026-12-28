package io.kottie.adapter.velocity

import io.kottie.api.proxy.ProxyPlayerSnapshot
import io.kottie.api.proxy.ProxyService
import io.kottie.api.proxy.RegisteredServerSnapshot
import io.kottie.core.proxy.InMemoryProxyService
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Hardened proxy presence tracker: idempotent login/quit/switch, startup reconcile,
 * optional stale eviction.
 */
class VelocityPresenceTracker(
    private val proxy: InMemoryProxyService = InMemoryProxyService()
) {
    private val log = LoggerFactory.getLogger(VelocityPresenceTracker::class.java)

    private val lastEventNanos = ConcurrentHashMap<UUID, Long>()
    private val seq = AtomicLong()

    val proxyService: ProxyService get() = proxy
    val memory: InMemoryProxyService get() = proxy

    /**
     * Idempotent login. Duplicate callbacks with same id/name are no-ops.
     */
    fun onLogin(playerId: UUID, username: String, serverName: String? = null) {
        val existing = proxy.getPlayer(playerId)
        if (existing != null &&
            existing.username == username &&
            existing.currentServer == serverName
        ) {
            return
        }
        proxy.playerConnected(
            ProxyPlayerSnapshot(
                uniqueId = playerId,
                username = username,
                currentServer = serverName
            )
        )
        touch(playerId)
        seq.incrementAndGet()
    }

    fun onDisconnect(playerId: UUID) {
        if (proxy.getPlayer(playerId) == null) return
        proxy.playerDisconnected(playerId)
        lastEventNanos.remove(playerId)
        seq.incrementAndGet()
    }

    fun onServerSwitch(playerId: UUID, serverName: String?) {
        if (proxy.getPlayer(playerId) == null) {
            // switch without login — record minimal presence
            proxy.playerConnected(
                ProxyPlayerSnapshot(playerId, username = "unknown", currentServer = serverName)
            )
        } else {
            proxy.playerServerChanged(playerId, serverName)
        }
        touch(playerId)
        seq.incrementAndGet()
    }

    fun updateServer(snapshot: RegisteredServerSnapshot) {
        proxy.serverUpdated(snapshot)
    }

    fun removeServer(name: String) {
        proxy.serverRemoved(name)
    }

    /**
     * Replace online set with the authoritative host snapshot (startup / periodic reconcile).
     * Players not in [online] are disconnected; new ones are connected.
     */
    fun reconcilePlayers(online: Collection<ProxyPlayerSnapshot>) {
        val want = online.associateBy { it.uniqueId }
        val have = proxy.players().map { it.uniqueId }.toSet()
        for (id in have - want.keys) {
            proxy.playerDisconnected(id)
            lastEventNanos.remove(id)
        }
        for ((id, snap) in want) {
            val cur = proxy.getPlayer(id)
            if (cur == null ||
                cur.username != snap.username ||
                cur.currentServer != snap.currentServer
            ) {
                proxy.playerConnected(snap)
                touch(id)
            }
        }
        seq.incrementAndGet()
        log.debug("Presence reconciled: {} players", want.size)
    }

    /**
     * Drop players with no event for [staleAfterMs] (host should still prefer reconcile).
     */
    fun expireStale(staleAfterMs: Long, nowNanos: Long = System.nanoTime()): Int {
        if (staleAfterMs <= 0) return 0
        val threshold = nowNanos - staleAfterMs * 1_000_000L
        var removed = 0
        for ((id, nanos) in lastEventNanos.toMap()) {
            if (nanos < threshold) {
                onDisconnect(id)
                removed++
            }
        }
        return removed
    }

    fun eventSequence(): Long = seq.get()

    private fun touch(playerId: UUID) {
        lastEventNanos[playerId] = System.nanoTime()
    }
}
