package io.kottie.api.session

import io.kottie.api.protocol.ProtocolVersion
import io.kottie.api.server.ConnectionState
import io.kottie.api.world.LocationSnapshot
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Richer than a simple player snapshot: session-scoped state for a connected client.
 */
interface PlayerSession {
    val sessionId: UUID
    val playerId: UUID
    val username: String
    val protocol: ProtocolVersion?
    val connectionState: ConnectionState
    val locale: String?
    val viewDistance: Int?
    val brand: String?

    /** Last known location if the engine tracks it. */
    val location: LocationSnapshot?

    /** Session attribute bag (plugins may store transient data). */
    fun attrs(): MutableMap<String, Any?>

    fun <T : Any> getAttr(key: String): T?
    fun setAttr(key: String, value: Any?)
}

/**
 * Registry of active play sessions.
 */
interface PlayerSessionService {
    fun sessions(): Collection<PlayerSession>
    fun getByPlayerId(playerId: UUID): PlayerSession?
    fun getBySessionId(sessionId: UUID): PlayerSession?
    fun getByName(username: String): PlayerSession?

    /** Engine/host registers a session when entering PLAY (or earlier). */
    fun register(session: PlayerSession)

    fun unregister(sessionId: UUID)
}

/**
 * Mutable in-memory session used by engines and tests.
 */
class SimplePlayerSession(
    override val sessionId: UUID,
    override val playerId: UUID,
    override var username: String,
    override var protocol: ProtocolVersion? = null,
    override var connectionState: ConnectionState = ConnectionState.PLAY,
    override var locale: String? = null,
    override var viewDistance: Int? = null,
    override var brand: String? = null,
    override var location: LocationSnapshot? = null
) : PlayerSession {
    private val attributes = ConcurrentHashMap<String, Any?>()

    override fun attrs(): MutableMap<String, Any?> = attributes

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> getAttr(key: String): T? = attributes[key] as T?

    override fun setAttr(key: String, value: Any?) {
        if (value == null) attributes.remove(key) else attributes[key] = value
    }
}
