package io.kottie.api.connection

import io.kottie.api.protocol.NegotiatedSession
import io.kottie.api.protocol.ProtocolVersion
import io.kottie.api.server.ConnectionState
import java.util.UUID

interface Connection {
    val sessionId: UUID
    val state: ConnectionState
    val protocol: ProtocolVersion?
    val address: String?
    val hostname: String?
    val playerId: UUID?
    val username: String?

    fun disconnect(reason: String)
}

enum class PipelineStage {
    ACCEPT,
    HANDSHAKE,
    STATUS,
    LOGIN,
    PROTOCOL_NEGOTIATE,
    CONFIGURATION,
    PLAY,
    DISCONNECT
}

data class PipelineContext(
    val connection: Connection,
    val stage: PipelineStage,
    val negotiation: NegotiatedSession? = null,
    val attributes: MutableMap<String, Any?> = mutableMapOf()
) {
    @Volatile
    var cancelled: Boolean = false
        private set

    fun cancel() {
        cancelled = true
    }
}

fun interface PipelineHandler {
    fun handle(ctx: PipelineContext)
}

interface ConnectionPipeline {
    fun addLast(name: String, handler: PipelineHandler)
    fun addFirst(name: String, handler: PipelineHandler)
    fun remove(name: String): Boolean

    /**
     * Run handlers for [ctx.stage]. Returns false if cancelled or failed closed.
     * Prefer [fireDetailed] when you need the full outcome.
     */
    fun fire(ctx: PipelineContext): Boolean

    fun fireDetailed(ctx: PipelineContext): PipelineOutcome

    var exceptionHandler: PipelineExceptionHandler
}

interface ConnectionFactory {
    fun create(
        sessionId: UUID = UUID.randomUUID(),
        address: String? = null,
        hostname: String? = null
    ): Connection
}
