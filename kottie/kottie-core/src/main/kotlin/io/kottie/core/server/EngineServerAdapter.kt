package io.kottie.core.server

import io.kottie.api.scheduler.ServerScheduler
import io.kottie.core.scheduler.InMemoryServerScheduler
import io.kottie.server.ServerAdapter
import io.kottie.server.ServerEngine

/**
 * Adapts a [ServerEngine] into [ServerAdapter] for [io.kottie.core.KottieRuntime].
 */
class EngineServerAdapter(
    private val engine: ServerEngine,
    private val schedulerImpl: ServerScheduler = EngineBoundScheduler(engine)
) : ServerAdapter {

    override val scheduler: ServerScheduler get() = schedulerImpl
    override val serverName: String get() = engine.brand
    override val supportedVersions: Set<String> get() = setOf(engine.engineVersion)

    override fun initialize() {
        // engine.start is invoked by ServerBootstrap with config
    }

    override fun shutdown() {
        // engine.stop is invoked by ServerBootstrap
        (schedulerImpl as? InMemoryServerScheduler)?.shutdown()
        (schedulerImpl as? EngineBoundScheduler)?.shutdown()
    }
}

/**
 * Scheduler that treats the engine primary thread as the "server thread".
 */
class EngineBoundScheduler(
    private val engine: ServerEngine
) : ServerScheduler {
    private val fallback = InMemoryServerScheduler()

    override suspend fun <T> onServerThread(block: () -> T): T {
        if (isServerThread()) return block()
        return fallback.onServerThread(block)
    }

    override fun executeOnServerThread(block: () -> Unit) {
        if (isServerThread()) block()
        else fallback.executeOnServerThread(block)
    }

    override fun isServerThread(): Boolean = engine.isPrimaryThread()

    override fun ioDispatcher() = fallback.ioDispatcher()

    override fun computeDispatcher() = fallback.computeDispatcher()

    fun shutdown() {
        fallback.shutdown()
    }
}
