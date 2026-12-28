package io.kottie.testkit

import io.kottie.api.chunk.ChunkPos
import io.kottie.api.command.CommandMeta
import io.kottie.api.command.CommandResult
import io.kottie.api.connection.PipelineContext
import io.kottie.api.connection.PipelineStage
import io.kottie.api.protocol.NegotiationRequest
import io.kottie.api.protocol.NegotiationResult
import io.kottie.api.protocol.ProtocolVersion
import io.kottie.api.server.ConnectionState
import io.kottie.api.session.SimplePlayerSession
import io.kottie.core.KottieRuntime
import io.kottie.core.connection.DefaultConnectionFactory
import io.kottie.core.connection.SimpleConnection
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class ServerApi284Test {

    @Test
    fun `protocol negotiation accepts in range`() {
        val runtime = KottieRuntime.start()
        try {
            val ok = runtime.protocolNegotiator.negotiate(
                NegotiationRequest(ProtocolVersion(767, "1.21"))
            )
            assertEquals(NegotiationResult.ACCEPTED, ok.result)
            val old = runtime.protocolNegotiator.negotiate(
                NegotiationRequest(ProtocolVersion(700, "old"))
            )
            assertEquals(NegotiationResult.OUTDATED_CLIENT, old.result)
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }

    @Test
    fun `connection pipeline cancel`() {
        val runtime = KottieRuntime.start()
        try {
            val saw = AtomicBoolean(false)
            runtime.connections.addLast("auth") { ctx ->
                if (ctx.stage == PipelineStage.LOGIN) ctx.cancel()
            }
            runtime.connections.addLast("after") { _ -> saw.set(true) }
            val conn = SimpleConnection(UUID.randomUUID())
            val ok = runtime.connections.fire(
                PipelineContext(conn, PipelineStage.LOGIN)
            )
            assertFalse(ok)
            assertFalse(saw.get())
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }

    @Test
    fun `player session register and attrs`() {
        val runtime = KottieRuntime.start()
        try {
            val id = UUID.randomUUID()
            val session = SimplePlayerSession(
                sessionId = UUID.randomUUID(),
                playerId = id,
                username = "Steve",
                protocol = ProtocolVersion(767),
                connectionState = ConnectionState.PLAY
            )
            session.setAttr("rank", "admin")
            runtime.sessions.register(session)
            assertEquals("admin", runtime.sessions.getByPlayerId(id)?.getAttr<String>("rank"))
            runtime.sessions.unregister(session.sessionId)
            assertNull(runtime.sessions.getByPlayerId(id))
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }

    @Test
    fun `chunk load and block set`() {
        val runtime = KottieRuntime.start()
        try {
            val world = runtime.worldAccess.get("world")!!
            val pos = ChunkPos("world", 0, 0)
            assertTrue(world.chunkService().requestLoad(pos))
            assertTrue(world.setBlockType(1, 64, 1, "minecraft:stone"))
            assertEquals("minecraft:stone", world.getBlockType(1, 64, 1))
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }

    @Test
    fun `command map parse tab and unknown`() = runBlocking {
        val runtime = KottieRuntime.start()
        try {
            runtime.commands.register(
                CommandMeta("hello", aliases = listOf("hi")),
                executor = { CommandResult.SUCCESS },
                tabCompleter = { listOf("world", "there") }
            )
            val ctx = runtime.commands.parse("hello there", senderName = "console")!!
            assertEquals("hello", ctx.label)
            assertEquals(CommandResult.SUCCESS, runtime.commands.dispatch(ctx))
            assertEquals(CommandResult.UNKNOWN, runtime.commands.dispatch(
                runtime.commands.parse("nope")!!
            ))
            assertTrue("hello" in runtime.commands.knownCommands())
            assertTrue(runtime.commands.tabComplete("he").any { it.startsWith("he") })
        } finally {
            runtime.onDisable(Duration.ofSeconds(2))
        }
    }

    @Test
    fun `connection factory`() {
        val factory = DefaultConnectionFactory()
        val c = factory.create(address = "127.0.0.1") as SimpleConnection
        assertEquals(ConnectionState.HANDSHAKE, c.state)
        c.disconnect("bye")
        assertEquals(ConnectionState.DISCONNECTED, c.state)
        assertEquals("bye", c.disconnectReason)
    }
}
