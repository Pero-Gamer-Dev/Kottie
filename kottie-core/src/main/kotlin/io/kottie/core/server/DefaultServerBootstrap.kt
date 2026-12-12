package io.kottie.core.server

import io.kottie.api.Kottie
import io.kottie.api.server.Server
import io.kottie.api.server.ServerBootstrap
import io.kottie.api.server.ServerBootstrapConfig
import io.kottie.api.server.ServerInfo
import io.kottie.api.server.TickService
import io.kottie.core.KottieRuntime
import io.kottie.server.ServerEngine
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Boots a [ServerEngine] + [KottieRuntime] so plugins see a Paper-like [Server] API.
 *
 * This is the entry point for **writing server software on Kottie**, not for
 * embedding inside Paper (use adapters for that).
 */
class DefaultServerBootstrap(
    private val engine: ServerEngine,
    override val config: ServerBootstrapConfig = ServerBootstrapConfig()
) : ServerBootstrap {

    private val log = LoggerFactory.getLogger(DefaultServerBootstrap::class.java)
    private val running = AtomicBoolean(false)

    private var runtime: KottieRuntime? = null
    private var server: DefaultServer? = null
    private var tickService: DefaultTickService? = null
    private var tickExecutor: java.util.concurrent.ScheduledExecutorService? = null

    override fun start(): Server {
        check(running.compareAndSet(false, true)) { "server already running" }

        engine.start(config)

        val adapter = EngineServerAdapter(engine)
        val rt = KottieRuntime.start(adapter)
        runtime = rt

        val ticks = DefaultTickService(config.tpsTarget)
        tickService = ticks

        if (config.autoLoadPlugins) {
            config.pluginsDirectory?.let { dir ->
                if (java.nio.file.Files.isDirectory(dir)) {
                    val report = rt.plugins.loadFromDirectory(dir)
                    log.info("Plugins discovered: {} failed={}", report.loaded, report.failed.keys)
                    runBlocking {
                        val failed = rt.plugins.enableAll()
                        if (failed.isNotEmpty()) log.warn("Plugins failed to enable: {}", failed)
                    }
                }
            }
        }

        val svc = DefaultServer(engine, rt, config, ticks)
        server = svc

        // Simple dedicated tick loop (engines that self-tick can no-op engine.tick)
        val periodMs = (1000L / config.tpsTarget.coerceAtLeast(1))
        val exec = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "kottie-server-tick").apply { isDaemon = true }
        }
        tickExecutor = exec
        exec.scheduleAtFixedRate({
            if (!running.get()) return@scheduleAtFixedRate
            try {
                engine.tick()
                ticks.pulse()
            } catch (t: Throwable) {
                log.error("Tick failure", t)
            }
        }, periodMs, periodMs, TimeUnit.MILLISECONDS)

        log.info(
            "Server started brand={} api={} mc={}",
            config.brand, config.apiVersion, config.minecraftVersions
        )
        return svc
    }

    override fun stop(reason: String) {
        if (!running.compareAndSet(true, false)) return
        // Mark server not running immediately (before slow plugin disable)
        server?.shutdown(reason)
        tickExecutor?.shutdownNow()
        tickExecutor = null
        runBlocking {
            try {
                runtime?.plugins?.disableAll()
            } catch (t: Throwable) {
                log.warn("Plugin disable during stop failed", t)
            }
            try {
                runtime?.onDisable(Duration.ofSeconds(5))
            } catch (t: Throwable) {
                log.warn("Runtime disable during stop failed", t)
            }
        }
        runtime = null
        try {
            engine.stop(reason)
        } catch (t: Throwable) {
            log.warn("Engine stop failed", t)
        }
        server = null
        tickService = null
        log.info("Server stopped: {}", reason)
    }
}

class DefaultServer(
    private val engine: ServerEngine,
    private val runtime: KottieRuntime,
    private val config: ServerBootstrapConfig,
    private val tickService: DefaultTickService
) : Server {

    @Volatile
    private var open = true

    override val info: ServerInfo = ServerInfo(
        name = config.brand,
        version = config.version,
        apiVersion = config.apiVersion,
        minecraftVersions = config.minecraftVersions,
        brand = engine.brand,
        dataDirectory = config.dataDirectory
    )

    override val kottie: Kottie get() = runtime

    override var maxPlayers: Int = config.maxPlayers

    override val onlinePlayerCount: Int
        get() = engine.onlinePlayerCount()

    override val isRunning: Boolean
        get() = open

    override val isPrimaryThread: Boolean
        get() = engine.isPrimaryThread()

    override val tpsTarget: Int
        get() = config.tpsTarget

    override fun tps(): Double =
        engine.sampleTps().takeIf { it > 0 } ?: tickService.tps()

    override fun broadcast(message: String) {
        engine.broadcast(message)
        runtime.messenger.broadcast(message)
    }

    override fun shutdown(reason: String) {
        open = false
        // caller should also invoke bootstrap.stop; plugins may call this as a signal
        engine.broadcast(reason)
    }

    override fun worldNames(): Set<String> = engine.worldNames()

    val ticks: TickService get() = tickService
}
