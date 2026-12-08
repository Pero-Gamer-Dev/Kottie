package io.kottie.core

import io.kottie.api.Kottie
import io.kottie.api.command.CommandManager
import io.kottie.api.diagnostics.DiagnosticEvent
import io.kottie.api.diagnostics.DiagnosticSink
import io.kottie.api.ecs.ComponentRegistry
import io.kottie.api.config.ConfigService
import io.kottie.api.ecs.EntityStore
import io.kottie.api.event.EventBus
import io.kottie.api.lifecycle.LifecycleState
import io.kottie.api.lifecycle.PluginLifecycle
import io.kottie.api.messaging.Messenger
import io.kottie.api.messaging.RecordingMessenger
import io.kottie.api.permission.PermissionService
import io.kottie.api.player.PlayerService
import io.kottie.api.world.WorldService
import io.kottie.api.inventory.InventoryService
import io.kottie.api.inventory.MenuService
import io.kottie.api.scheduler.EntityRegionBridge
import io.kottie.api.scoreboard.ScoreboardService
import io.kottie.api.bossbar.BossBarService
import io.kottie.api.title.TitleService
import io.kottie.api.plugin.PluginLoader
import io.kottie.api.proxy.ProxyService
import io.kottie.api.connection.ConnectionPipeline
import io.kottie.api.chunk.WorldAccessService
import io.kottie.api.session.PlayerSessionService
import io.kottie.api.protocol.ProtocolNegotiator
import io.kottie.api.protocol.ProtocolRange
import io.kottie.api.protocol.ProtocolVersion
import io.kottie.api.protocol.RangeProtocolNegotiator
import io.kottie.core.connection.DefaultConnectionPipeline
import io.kottie.core.session.DefaultPlayerSessionService
import io.kottie.core.chunk.InMemoryWorldAccessService
import io.kottie.api.scheduler.RegionScheduler
import io.kottie.api.scheduler.ServerScheduler
import io.kottie.api.service.ServiceRegistry
import io.kottie.core.command.DefaultCommandManager
import io.kottie.core.event.DefaultEventBus
import io.kottie.core.permission.DefaultPermissionService
import io.kottie.core.player.InMemoryPlayerService
import io.kottie.core.world.InMemoryWorldService
import io.kottie.core.inventory.InMemoryInventoryService
import io.kottie.core.inventory.DefaultMenuService
import io.kottie.core.scoreboard.InMemoryScoreboardService
import io.kottie.core.bossbar.InMemoryBossBarService
import io.kottie.core.title.RecordingTitleService
import io.kottie.core.plugin.DefaultPluginLoader
import io.kottie.core.proxy.InMemoryProxyService
import io.kottie.core.scheduler.FallbackRegionScheduler
import io.kottie.core.scheduler.InMemoryServerScheduler
import io.kottie.core.service.DefaultServiceRegistry
import io.kottie.core.service.DefaultCapabilityRegistry
import io.kottie.core.runtime.RuntimeServiceOverrides
import io.kottie.core.runtime.KottieRuntimeBuilder
import io.kottie.api.service.CapabilityRegistry
import io.kottie.coroutines.CancellableScope
import io.kottie.coroutines.createPluginScope
import io.kottie.ecs.DefaultComponentRegistry
import io.kottie.config.DefaultConfigService
import io.kottie.ecs.DefaultEntityStore
import io.kottie.server.ServerAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

/**
 * Runtime that owns lifecycle, scopes, scheduler, event bus, and ECS baseline.
 */
class KottieRuntime(
    private val adapter: ServerAdapter? = null,
    private val diagnosticSink: DiagnosticSink? = null,
    private val overrides: RuntimeServiceOverrides = RuntimeServiceOverrides()
) : Kottie, PluginLifecycle {

    private val log = LoggerFactory.getLogger(KottieRuntime::class.java)
    private val stateRef = AtomicReference(LifecycleState.DISCOVERED)
    private val sinks = CopyOnWriteArrayList<DiagnosticSink>()

    init {
        diagnosticSink?.let { sinks.add(it) }
        sinks.add(DiagnosticSink { event ->
            when (event.category) {
                DiagnosticEvent.Category.ERROR ->
                    log.error("{} {}", event.message, event.attributes, event.throwable)
                DiagnosticEvent.Category.SHUTDOWN, DiagnosticEvent.Category.CANCELLATION ->
                    log.warn("{} {}", event.message, event.attributes)
                else ->
                    log.info("{} {}", event.message, event.attributes)
            }
        })
    }

    override val state: LifecycleState get() = stateRef.get()

    private val rawScope = createPluginScope("kottie-runtime")
    private val cancellableScope = CancellableScope(rawScope)
    override val scope: CoroutineScope get() = cancellableScope

    private val internalScheduler = InMemoryServerScheduler()
    override val scheduler: ServerScheduler
        get() = adapter?.scheduler ?: internalScheduler

    override val eventBus: EventBus = DefaultEventBus(rawScope)

    override val entityStore: EntityStore = DefaultEntityStore()
    override val componentRegistry: ComponentRegistry = DefaultComponentRegistry()
    override val config: ConfigService = DefaultConfigService()

    override val permissions: PermissionService = overrides.permissions ?: DefaultPermissionService()
    override val commands: CommandManager = DefaultCommandManager(permissions)
    override val messenger: Messenger = overrides.messenger ?: RecordingMessenger()
    override val services: ServiceRegistry = DefaultServiceRegistry()
    private val regionScheduler = FallbackRegionScheduler(scheduler)
    private val regionOverride: RegionScheduler? = overrides.regions
    override val regions: RegionScheduler get() = regionOverride ?: regionScheduler

    override val players: PlayerService = overrides.players ?: InMemoryPlayerService()
    override val worlds: WorldService = overrides.worlds ?: InMemoryWorldService()
    override val inventories: InventoryService = overrides.inventories ?: InMemoryInventoryService()
    override val menus: MenuService = overrides.menus ?: DefaultMenuService()
    override val entityRegions: EntityRegionBridge get() = (regions as? EntityRegionBridge) ?: regionScheduler
    override val scoreboards: ScoreboardService = overrides.scoreboards ?: InMemoryScoreboardService()
    override val bossBars: BossBarService = overrides.bossBars ?: InMemoryBossBarService()
    override val titles: TitleService = overrides.titles ?: RecordingTitleService()
    override val plugins: PluginLoader = overrides.plugins ?: DefaultPluginLoader()
    override val proxy: ProxyService = overrides.proxy ?: InMemoryProxyService()
    override val connections: ConnectionPipeline = overrides.connections ?: DefaultConnectionPipeline()
    override val sessions: PlayerSessionService = overrides.sessions ?: DefaultPlayerSessionService()
    override val worldAccess: WorldAccessService = overrides.worldAccess ?: InMemoryWorldAccessService()
    override val protocolNegotiator: ProtocolNegotiator =
        overrides.protocolNegotiator ?: RangeProtocolNegotiator(
            ProtocolRange(ProtocolVersion(765, "1.20.4"), ProtocolVersion(767, "1.21")),
            io.kottie.api.protocol.ProtocolNegotiationPolicy(
                mode = io.kottie.api.protocol.ProtocolCompatibilityMode.ACCEPT_RANGE
            )
        )
    override val capabilities: CapabilityRegistry =
        overrides.capabilities ?: DefaultCapabilityRegistry.forTestMode()

    override val lifecycle: PluginLifecycle get() = this

    fun addDiagnosticSink(sink: DiagnosticSink) {
        sinks.add(sink)
    }

    private fun report(
        category: DiagnosticEvent.Category,
        message: String,
        t: Throwable? = null,
        attrs: Map<String, String> = emptyMap()
    ) {
        val event = DiagnosticEvent(category, message, t, attrs)
        sinks.forEach { sink ->
            try {
                sink.report(event)
            } catch (_: Throwable) {
                // never let a sink crash the runtime
            }
        }
    }

    override suspend fun onEnable() {
        val current = stateRef.get()
        if (current != LifecycleState.DISCOVERED && current != LifecycleState.RESOLVING) {
            error("Cannot enable from state $current")
        }
        if (!stateRef.compareAndSet(current, LifecycleState.STARTING)) {
            error("Concurrent enable transition failed (was $current)")
        }
        report(DiagnosticEvent.Category.LIFECYCLE, "Runtime starting", attrs = mapOf("from" to current.name))

        try {
            adapter?.initialize()
            stateRef.set(LifecycleState.RUNNING)
            Kottie.setInstance(this)
            report(
                DiagnosticEvent.Category.LIFECYCLE,
                "Runtime started",
                attrs = mapOf("adapter" to (adapter?.serverName ?: "in-memory"))
            )
        } catch (t: Throwable) {
            stateRef.set(LifecycleState.FAILED)
            report(DiagnosticEvent.Category.ERROR, "Runtime failed to start", t)
            throw t
        }
    }

    override suspend fun onDisable(timeout: Duration) {
        val current = stateRef.get()
        if (current == LifecycleState.STOPPED || current == LifecycleState.STOPPING) {
            report(DiagnosticEvent.Category.LIFECYCLE, "Disable ignored; already $current")
            return
        }
        if (!stateRef.compareAndSet(current, LifecycleState.STOPPING) &&
            current != LifecycleState.RUNNING &&
            current != LifecycleState.FAILED
        ) {
            report(DiagnosticEvent.Category.LIFECYCLE, "Disable from unexpected state $current")
        } else {
            stateRef.set(LifecycleState.STOPPING)
        }

        report(
            DiagnosticEvent.Category.SHUTDOWN,
            "Runtime shutting down",
            attrs = mapOf("timeoutMs" to timeout.toMillis().toString())
        )

        try {
            val unfinished = cancellableScope.cancelAndJoinWithTimeout(timeout, "runtime-disable")
            if (unfinished.isNotEmpty()) {
                report(
                    DiagnosticEvent.Category.CANCELLATION,
                    "Shutdown timeout; ${unfinished.size} job(s) still active",
                    attrs = mapOf(
                        "unfinished" to unfinished.size.toString(),
                        "timeoutMs" to timeout.toMillis().toString()
                    )
                )
            } else {
                report(DiagnosticEvent.Category.CANCELLATION, "All runtime jobs cancelled cleanly")
            }

            adapter?.shutdown()
            (scheduler as? InMemoryServerScheduler)?.shutdown()
            regionScheduler.shutdown()
            Kottie.clearInstance()
            stateRef.set(LifecycleState.STOPPED)
            report(DiagnosticEvent.Category.LIFECYCLE, "Runtime stopped")
        } catch (t: Throwable) {
            stateRef.set(LifecycleState.FAILED)
            report(DiagnosticEvent.Category.ERROR, "Runtime failed during shutdown", t)
            throw t
        }
    }

    companion object {
        fun builder(): KottieRuntimeBuilder = KottieRuntimeBuilder()

        fun start(
            adapter: ServerAdapter? = null,
            diagnosticSink: DiagnosticSink? = null
        ): KottieRuntime {
            val runtime = KottieRuntime(adapter, diagnosticSink)
            runBlocking { runtime.onEnable() }
            return runtime
        }
    }
}
