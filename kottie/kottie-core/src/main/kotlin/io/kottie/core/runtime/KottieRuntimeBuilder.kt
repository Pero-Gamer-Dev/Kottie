package io.kottie.core.runtime

import io.kottie.api.bossbar.BossBarService
import io.kottie.api.chunk.WorldAccessService
import io.kottie.api.connection.ConnectionPipeline
import io.kottie.api.diagnostics.DiagnosticSink
import io.kottie.api.inventory.InventoryService
import io.kottie.api.inventory.MenuService
import io.kottie.api.messaging.Messenger
import io.kottie.api.permission.PermissionService
import io.kottie.api.player.PlayerService
import io.kottie.api.plugin.PluginLoader
import io.kottie.api.protocol.ProtocolNegotiator
import io.kottie.api.proxy.ProxyService
import io.kottie.api.scheduler.RegionScheduler
import io.kottie.api.scoreboard.ScoreboardService
import io.kottie.api.service.CapabilityRegistry
import io.kottie.api.service.CapabilityState
import io.kottie.api.service.KottieCapability
import io.kottie.api.session.PlayerSessionService
import io.kottie.api.title.TitleService
import io.kottie.api.world.WorldService
import io.kottie.core.KottieRuntime
import io.kottie.core.service.DefaultCapabilityRegistry
import io.kottie.server.ServerAdapter

class KottieRuntimeBuilder {
    private var adapter: ServerAdapter? = null
    private var diagnosticSink: DiagnosticSink? = null
    private var mode: RuntimeMode = RuntimeMode.TEST

    var players: PlayerService? = null
    var worlds: WorldService? = null
    var inventories: InventoryService? = null
    var menus: MenuService? = null
    var messenger: Messenger? = null
    var permissions: PermissionService? = null
    var scoreboards: ScoreboardService? = null
    var bossBars: BossBarService? = null
    var titles: TitleService? = null
    var plugins: PluginLoader? = null
    var proxy: ProxyService? = null
    var connections: ConnectionPipeline? = null
    var sessions: PlayerSessionService? = null
    var worldAccess: WorldAccessService? = null
    var protocolNegotiator: ProtocolNegotiator? = null
    var regions: RegionScheduler? = null
    var capabilities: CapabilityRegistry? = null

    fun adapter(adapter: ServerAdapter?) = apply { this.adapter = adapter }
    fun diagnostics(sink: DiagnosticSink?) = apply { this.diagnosticSink = sink }
    fun mode(mode: RuntimeMode) = apply { this.mode = mode }

    fun service(players: PlayerService) = apply { this.players = players }
    fun service(worlds: WorldService) = apply { this.worlds = worlds }
    fun service(inventories: InventoryService) = apply { this.inventories = inventories }
    fun service(messenger: Messenger) = apply { this.messenger = messenger }
    fun service(permissions: PermissionService) = apply { this.permissions = permissions }
    fun service(proxy: ProxyService) = apply { this.proxy = proxy }
    fun service(plugins: PluginLoader) = apply { this.plugins = plugins }

    fun build(): KottieRuntime {
        val caps = capabilities ?: when (mode) {
            RuntimeMode.TEST -> DefaultCapabilityRegistry.forTestMode()
            RuntimeMode.STANDALONE -> DefaultCapabilityRegistry.forStandaloneMode()
            RuntimeMode.PAPER -> DefaultCapabilityRegistry.forPaperHostMode()
            RuntimeMode.VELOCITY -> DefaultCapabilityRegistry.forVelocityHostMode()
        }
        val reg = caps as? DefaultCapabilityRegistry
        if (reg != null && mode != RuntimeMode.TEST) {
            players?.let {
                reg.set(KottieCapability.PLAYERS, CapabilityState.AVAILABLE, provider = it::class.simpleName)
            }
            worlds?.let {
                reg.set(KottieCapability.WORLDS, CapabilityState.AVAILABLE, provider = it::class.simpleName)
            }
            inventories?.let {
                reg.set(KottieCapability.INVENTORIES, CapabilityState.AVAILABLE, provider = it::class.simpleName)
            }
            proxy?.let {
                reg.set(KottieCapability.PROXY_PRESENCE, CapabilityState.AVAILABLE, provider = it::class.simpleName)
            }
        }
        return KottieRuntime(
            adapter = adapter,
            diagnosticSink = diagnosticSink,
            overrides = RuntimeServiceOverrides(
                players = players,
                worlds = worlds,
                inventories = inventories,
                menus = menus,
                messenger = messenger,
                permissions = permissions,
                scoreboards = scoreboards,
                bossBars = bossBars,
                titles = titles,
                plugins = plugins,
                proxy = proxy,
                connections = connections,
                sessions = sessions,
                worldAccess = worldAccess,
                protocolNegotiator = protocolNegotiator,
                regions = regions,
                capabilities = caps
            )
        )
    }

    fun start(): KottieRuntime {
        val runtime = build()
        kotlinx.coroutines.runBlocking { runtime.onEnable() }
        return runtime
    }
}

enum class RuntimeMode {
    TEST,
    STANDALONE,
    PAPER,
    VELOCITY
}

data class RuntimeServiceOverrides(
    val players: PlayerService? = null,
    val worlds: WorldService? = null,
    val inventories: InventoryService? = null,
    val menus: MenuService? = null,
    val messenger: Messenger? = null,
    val permissions: PermissionService? = null,
    val scoreboards: ScoreboardService? = null,
    val bossBars: BossBarService? = null,
    val titles: TitleService? = null,
    val plugins: PluginLoader? = null,
    val proxy: ProxyService? = null,
    val connections: ConnectionPipeline? = null,
    val sessions: PlayerSessionService? = null,
    val worldAccess: WorldAccessService? = null,
    val protocolNegotiator: ProtocolNegotiator? = null,
    val regions: RegionScheduler? = null,
    val capabilities: CapabilityRegistry? = null
)
