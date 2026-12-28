package io.kottie.server

import io.kottie.api.server.ConnectionState
import io.kottie.api.server.PlayerConnection
import io.kottie.api.server.ServerBootstrapConfig
import io.kottie.api.server.TickHandler
import java.util.UUID

/**
 * SPI implemented by **Minecraft server software** built on Kottie.
 *
 * This is the boundary between:
 * - **API** (`io.kottie.api.*`) — what plugins and tooling see
 * - **Engine** — protocol, world simulation, chunk I/O, auth (your process)
 *
 * Analogous to how CraftBukkit implements Bukkit: you implement [ServerEngine],
 * plugins only see [io.kottie.api.server.Server] + [io.kottie.api.Kottie].
 */
interface ServerEngine {
    val brand: String
    val engineVersion: String

    /**
     * Start network listeners, world load, etc. Called once before plugins enable.
     */
    fun start(config: ServerBootstrapConfig)

    /**
     * Stop accepting connections and flush worlds. Called after plugins disable.
     */
    fun stop(reason: String)

    fun isPrimaryThread(): Boolean

    fun onlinePlayerCount(): Int

    fun worldNames(): Set<String>

    fun broadcast(message: String)

    /**
     * Kick / disconnect by player id if online.
     */
    fun disconnect(playerId: UUID, reason: String): Boolean

    /**
     * Current connections (including non-PLAY if the engine tracks them).
     */
    fun connections(): Collection<PlayerConnection>

    /**
     * Drive one game tick. Default bootstrap may call this from an internal loop;
     * Folia-like engines may no-op and tick regions themselves.
     */
    fun tick()

    /**
     * Optional TPS sample for [io.kottie.api.server.Server.tps].
     */
    fun sampleTps(): Double = 20.0
}

/**
 * Minimal in-process engine for tests and API demos (no real protocol).
 */
class StandaloneServerEngine(
    override val brand: String = "KottieStandalone",
    override val engineVersion: String = "2.8.3"
) : ServerEngine {

    @Volatile private var running = false
    private val worlds = linkedSetOf("world")
    private val connectionMap = java.util.concurrent.ConcurrentHashMap<UUID, PlayerConnection>()
    private val primaryThread = AtomicThread()

    override fun start(config: ServerBootstrapConfig) {
        running = true
        primaryThread.set(Thread.currentThread())
        if (worlds.isEmpty()) worlds.add("world")
    }

    override fun stop(reason: String) {
        running = false
        connectionMap.clear()
    }

    override fun isPrimaryThread(): Boolean =
        Thread.currentThread() === primaryThread.get()

    override fun onlinePlayerCount(): Int =
        connectionMap.values.count { it.state == ConnectionState.PLAY }

    override fun worldNames(): Set<String> = worlds.toSet()

    override fun broadcast(message: String) {
        // no-op network; tests observe via diagnostics if needed
    }

    override fun disconnect(playerId: UUID, reason: String): Boolean {
        val removed = connectionMap.entries.removeIf { it.value.playerId == playerId }
        return removed
    }

    override fun connections(): Collection<PlayerConnection> = connectionMap.values.toList()

    override fun tick() {
        // standalone: nothing to simulate
    }

    /** Test helper: simulate a PLAY connection. */
    fun simulateJoin(playerId: UUID, name: String) {
        connectionMap[playerId] = PlayerConnection(
            sessionId = playerId,
            playerId = playerId,
            name = name,
            protocolVersion = 767,
            address = "127.0.0.1",
            state = ConnectionState.PLAY
        )
    }

    fun simulateQuit(playerId: UUID) {
        connectionMap.remove(playerId)
    }

    private class AtomicThread {
        @Volatile private var t: Thread? = null
        fun set(thread: Thread) { t = thread }
        fun get(): Thread? = t
    }
}
