package io.kottie.core.session

import io.kottie.api.session.PlayerSession
import io.kottie.api.session.PlayerSessionService
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DefaultPlayerSessionService : PlayerSessionService {
    private val bySession = ConcurrentHashMap<UUID, PlayerSession>()
    private val byPlayer = ConcurrentHashMap<UUID, PlayerSession>()

    override fun sessions(): Collection<PlayerSession> = bySession.values.toList()

    override fun getByPlayerId(playerId: UUID): PlayerSession? = byPlayer[playerId]

    override fun getBySessionId(sessionId: UUID): PlayerSession? = bySession[sessionId]

    override fun getByName(username: String): PlayerSession? =
        bySession.values.find { it.username.equals(username, ignoreCase = true) }

    override fun register(session: PlayerSession) {
        bySession[session.sessionId] = session
        byPlayer[session.playerId] = session
    }

    override fun unregister(sessionId: UUID) {
        val s = bySession.remove(sessionId) ?: return
        byPlayer.remove(s.playerId, s)
    }
}
