package io.kottie.testkit

import io.kottie.api.connection.PipelineFailureAction
import io.kottie.api.connection.PipelineOutcomeKind
import io.kottie.api.connection.PipelineStage
import io.kottie.api.connection.PipelineContext
import io.kottie.api.protocol.NegotiationRequest
import io.kottie.api.protocol.NegotiationResult
import io.kottie.api.protocol.ProtocolCompatibilityMode
import io.kottie.api.protocol.ProtocolNegotiationPolicy
import io.kottie.api.protocol.ProtocolRange
import io.kottie.api.protocol.ProtocolVersion
import io.kottie.api.protocol.RangeProtocolNegotiator
import io.kottie.api.service.CapabilityState
import io.kottie.api.service.KottieCapability
import io.kottie.core.KottieRuntime
import io.kottie.core.connection.DefaultConnectionPipeline
import io.kottie.core.connection.SimpleConnection
import io.kottie.core.plugin.DefaultPluginLoader
import io.kottie.core.plugin.descriptor.KottieYamlDescriptorParser
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID

class Foundation285Test {

    private val range = ProtocolRange(
        ProtocolVersion(765, "1.20.4"),
        ProtocolVersion(767, "1.21")
    )

    @Test
    fun `accept range boundaries`() {
        val n = RangeProtocolNegotiator(range)
        assertEquals(
            NegotiationResult.ACCEPTED,
            n.negotiate(NegotiationRequest(ProtocolVersion(765))).result
        )
        assertEquals(
            NegotiationResult.ACCEPTED,
            n.negotiate(NegotiationRequest(ProtocolVersion(767))).result
        )
        assertEquals(
            NegotiationResult.OUTDATED_CLIENT,
            n.negotiate(NegotiationRequest(ProtocolVersion(764))).result
        )
        assertEquals(
            NegotiationResult.OUTDATED_SERVER,
            n.negotiate(NegotiationRequest(ProtocolVersion(768))).result
        )
    }

    @Test
    fun `exact only mode`() {
        val n = RangeProtocolNegotiator(
            range,
            ProtocolNegotiationPolicy(
                mode = ProtocolCompatibilityMode.EXACT_ONLY,
                preferred = ProtocolVersion(767, "1.21")
            )
        )
        assertEquals(
            NegotiationResult.ACCEPTED,
            n.negotiate(NegotiationRequest(ProtocolVersion(767))).result
        )
        assertEquals(
            NegotiationResult.REJECTED,
            n.negotiate(NegotiationRequest(ProtocolVersion(766))).result
        )
    }

    @Test
    fun `select supported switch only when allowed`() {
        val noSwitch = RangeProtocolNegotiator(
            range,
            ProtocolNegotiationPolicy(
                mode = ProtocolCompatibilityMode.SELECT_SUPPORTED,
                preferred = ProtocolVersion(767),
                allowProtocolSwitch = false
            )
        )
        assertEquals(
            NegotiationResult.ACCEPTED,
            noSwitch.negotiate(NegotiationRequest(ProtocolVersion(766))).result
        )

        val withSwitch = RangeProtocolNegotiator(
            range,
            ProtocolNegotiationPolicy(
                mode = ProtocolCompatibilityMode.SELECT_SUPPORTED,
                preferred = ProtocolVersion(767),
                allowProtocolSwitch = true
            )
        )
        val sw = withSwitch.negotiate(NegotiationRequest(ProtocolVersion(766)))
        assertEquals(NegotiationResult.SWITCH, sw.result)
        assertEquals(767, sw.selected?.number)
    }

    @Test
    fun `invalid preferred fails construction`() {
        assertThrows(IllegalArgumentException::class.java) {
            RangeProtocolNegotiator(
                range,
                ProtocolNegotiationPolicy(preferred = ProtocolVersion(800))
            )
        }
    }

    @Test
    fun `pipeline disconnect on handler throw by default`() {
        val pipeline = DefaultConnectionPipeline()
        pipeline.addLast("bad") { throw IllegalStateException("boom") }
        val conn = SimpleConnection(UUID.randomUUID())
        val outcome = pipeline.fireDetailed(PipelineContext(conn, PipelineStage.LOGIN))
        assertEquals(PipelineOutcomeKind.DISCONNECTED, outcome.kind)
        assertNotNull(outcome.failure)
        assertEquals("bad", outcome.failure!!.handlerName)
    }

    @Test
    fun `pipeline continue policy`() {
        val pipeline = DefaultConnectionPipeline { PipelineFailureAction.CONTINUE }
        var second = false
        pipeline.addLast("bad") { throw RuntimeException("x") }
        pipeline.addLast("ok") { second = true }
        val conn = SimpleConnection(UUID.randomUUID())
        val outcome = pipeline.fireDetailed(PipelineContext(conn, PipelineStage.STATUS))
        assertEquals(PipelineOutcomeKind.SUCCESS, outcome.kind)
        assertTrue(second)
    }

    @Test
    fun `yaml block list depend`() {
        val desc = KottieYamlDescriptorParser().parse(
            """
            id: shop
            name: Shop
            version: 1.0
            depend:
              - economy
              - core
            softdepend:
              - vault
            """.trimIndent()
        )
        assertEquals(listOf("economy", "core"), desc.depend)
        assertEquals(listOf("vault"), desc.softDepend)
    }

    @Test
    fun `hard dependency must be enabled first`() = runBlocking {
        val loader = DefaultPluginLoader()
        loader.register(io.kottie.api.plugin.PluginDescription("core", "Core", "1"))
        loader.register(
            io.kottie.api.plugin.PluginDescription("app", "App", "1", depend = listOf("core"))
        )
        assertFalse(loader.enable("app"))
        assertTrue(loader.enable("core"))
        assertTrue(loader.enable("app"))
    }

    @Test
    fun `capabilities explicit test mode`() {
        val runtime = KottieRuntime.start()
        try {
            assertTrue(runtime.capabilities.isAvailable(KottieCapability.PLAYERS))
            assertEquals(
                CapabilityState.UNAVAILABLE,
                runtime.capabilities.status(KottieCapability.REDIS_NETWORKING).state
            )
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }
}
