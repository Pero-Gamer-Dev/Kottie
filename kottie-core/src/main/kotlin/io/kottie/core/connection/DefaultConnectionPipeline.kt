package io.kottie.core.connection

import io.kottie.api.connection.Connection
import io.kottie.api.connection.ConnectionFactory
import io.kottie.api.connection.ConnectionPipeline
import io.kottie.api.connection.PipelineContext
import io.kottie.api.connection.PipelineExceptionHandler
import io.kottie.api.connection.PipelineFailure
import io.kottie.api.connection.PipelineFailureAction
import io.kottie.api.connection.PipelineHandler
import io.kottie.api.connection.PipelineOutcome
import io.kottie.api.connection.PipelineOutcomeKind
import io.kottie.api.protocol.ProtocolVersion
import io.kottie.api.server.ConnectionState
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class DefaultConnectionPipeline(
    exceptionHandler: PipelineExceptionHandler = DefaultPipelineExceptionHandler
) : ConnectionPipeline {

    private val log = LoggerFactory.getLogger(DefaultConnectionPipeline::class.java)

    private data class Named(val name: String, val handler: PipelineHandler)

    private val handlers = CopyOnWriteArrayList<Named>()

    @Volatile
    override var exceptionHandler: PipelineExceptionHandler = exceptionHandler

    override fun addLast(name: String, handler: PipelineHandler) {
        require(name.isNotBlank())
        handlers.removeIf { it.name == name }
        handlers.add(Named(name, handler))
    }

    override fun addFirst(name: String, handler: PipelineHandler) {
        require(name.isNotBlank())
        handlers.removeIf { it.name == name }
        handlers.add(0, Named(name, handler))
    }

    override fun remove(name: String): Boolean =
        handlers.removeIf { it.name == name }

    override fun fire(ctx: PipelineContext): Boolean {
        val outcome = fireDetailed(ctx)
        return outcome.kind == PipelineOutcomeKind.SUCCESS
    }

    override fun fireDetailed(ctx: PipelineContext): PipelineOutcome {
        // Snapshot list so concurrent add/remove does not double-invoke mid-dispatch
        val snapshot = handlers.toList()
        for (named in snapshot) {
            try {
                named.handler.handle(ctx)
            } catch (t: Throwable) {
                if (t is VirtualMachineError || t is ThreadDeath) throw t
                val failure = PipelineFailure(
                    handlerName = named.name,
                    connectionId = ctx.connection.sessionId,
                    stage = ctx.stage,
                    cause = t
                )
                log.error(
                    "Pipeline handler '{}' failed at {} for connection {}",
                    named.name, ctx.stage, ctx.connection.sessionId, t
                )
                val action = try {
                    exceptionHandler.handle(failure)
                } catch (handlerError: Throwable) {
                    if (handlerError is VirtualMachineError || handlerError is ThreadDeath) {
                        throw handlerError
                    }
                    log.error("Pipeline exception handler failed", handlerError)
                    PipelineFailureAction.DISCONNECT
                }
                when (action) {
                    PipelineFailureAction.CONTINUE -> {
                        // proceed to next handler
                    }
                    PipelineFailureAction.CANCEL -> {
                        ctx.cancel()
                        return PipelineOutcome(
                            kind = PipelineOutcomeKind.CANCELLED,
                            failure = failure,
                            cancelled = true
                        )
                    }
                    PipelineFailureAction.DISCONNECT -> {
                        ctx.cancel()
                        runCatching {
                            ctx.connection.disconnect("pipeline failure in ${named.name}: ${t.message}")
                        }
                        return PipelineOutcome(
                            kind = PipelineOutcomeKind.DISCONNECTED,
                            failure = failure,
                            cancelled = true
                        )
                    }
                }
            }
            if (ctx.cancelled) {
                return PipelineOutcome(kind = PipelineOutcomeKind.CANCELLED, cancelled = true)
            }
            if (ctx.connection.state == ConnectionState.DISCONNECTED) {
                return PipelineOutcome(kind = PipelineOutcomeKind.DISCONNECTED, cancelled = true)
            }
        }
        return PipelineOutcome(kind = PipelineOutcomeKind.SUCCESS)
    }
}

object DefaultPipelineExceptionHandler : PipelineExceptionHandler {
    override fun handle(failure: PipelineFailure): PipelineFailureAction {
        // Critical stages default to disconnect; observational stages may continue via custom handler
        return when (failure.stage) {
            null -> PipelineFailureAction.DISCONNECT
            io.kottie.api.connection.PipelineStage.STATUS -> PipelineFailureAction.CONTINUE
            else -> PipelineFailureAction.DISCONNECT
        }
    }
}

class SimpleConnection(
    override val sessionId: UUID,
    override var state: ConnectionState = ConnectionState.HANDSHAKE,
    override var protocol: ProtocolVersion? = null,
    override val address: String? = null,
    override val hostname: String? = null,
    override var playerId: UUID? = null,
    override var username: String? = null
) : Connection {
    @Volatile
    var disconnectReason: String? = null
        private set

    override fun disconnect(reason: String) {
        disconnectReason = reason
        state = ConnectionState.DISCONNECTED
    }
}

class DefaultConnectionFactory : ConnectionFactory {
    private val live = ConcurrentHashMap<UUID, SimpleConnection>()

    override fun create(
        sessionId: UUID,
        address: String?,
        hostname: String?
    ): Connection {
        val c = SimpleConnection(sessionId, address = address, hostname = hostname)
        live[sessionId] = c
        return c
    }

    fun get(sessionId: UUID): SimpleConnection? = live[sessionId]

    fun remove(sessionId: UUID) {
        live.remove(sessionId)
    }
}
