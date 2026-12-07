package io.kottie.api.server

import io.kottie.api.Kottie
import java.nio.file.Path
import java.util.UUID

/**
 * High-level Minecraft **server software** façade (Bukkit/Paper-shaped).
 *
 * Implementations may be:
 * - a greenfield server engine that speaks the game protocol
 * - a bridge that embeds Kottie on top of Paper/Velocity
 *
 * Plugin authors depend only on this API + [Kottie], never on NMS.
 */
interface Server {
    val info: ServerInfo
    val kottie: Kottie

    /** Max players advertised / enforced by the engine. */
    var maxPlayers: Int

    val onlinePlayerCount: Int
    val isRunning: Boolean
    val isPrimaryThread: Boolean

    /**
     * Tick rate target (default 20). Engines may clamp this.
     */
    val tpsTarget: Int

    /**
     * Approximate recent TPS (engine-provided; default implementation may return [tpsTarget]).
     */
    fun tps(): Double

    /**
     * Broadcast a plain message to all online players.
     */
    fun broadcast(message: String)

    /**
     * Schedule a graceful stop. [reason] is for logs / kick messages.
     */
    fun shutdown(reason: String = "Server closed")

    /**
     * World names currently loaded (snapshot).
     */
    fun worldNames(): Set<String>
}

data class ServerInfo(
    val name: String,
    val version: String,
    val apiVersion: String,
    val minecraftVersions: Set<String>,
    val brand: String = "Kottie",
    val dataDirectory: Path? = null
)

/**
 * Configuration for booting a Kottie-based server process.
 */
data class ServerBootstrapConfig(
    val brand: String = "Kottie",
    val version: String = "2.8.4",
    val apiVersion: String = "2.8",
    val minecraftVersions: Set<String> = setOf("1.21"),
    val maxPlayers: Int = 20,
    val tpsTarget: Int = 20,
    val dataDirectory: Path? = null,
    val pluginsDirectory: Path? = null,
    /**
     * When true, [io.kottie.api.plugin.PluginLoader.loadFromDirectory] runs on startup.
     */
    val autoLoadPlugins: Boolean = true
)

/**
 * Entry point used by **server software authors** to boot an engine + Kottie API.
 *
 * ```kotlin
 * val engine = MyProtocolEngine() // implements ServerEngine
 * val server = ServerBootstrap(engine, config).start()
 * // plugins use Server / Kottie APIs only
 * ```
 */
interface ServerBootstrap {
    val config: ServerBootstrapConfig
    fun start(): Server
    fun stop(reason: String = "Server closed")
}

/**
 * Per-connection session identity (protocol layer fills this in).
 */
data class PlayerConnection(
    val sessionId: UUID,
    val playerId: UUID?,
    val name: String?,
    val protocolVersion: Int,
    val address: String?,
    val state: ConnectionState
)

enum class ConnectionState {
    HANDSHAKE,
    STATUS,
    LOGIN,
    CONFIGURATION,
    PLAY,
    DISCONNECTED
}

/**
 * Game loop / heartbeat observable by plugins and the engine.
 */
interface TickService {
    val currentTick: Long
    val tpsTarget: Int
    fun tps(): Double

    /**
     * Register a callback invoked once per server tick on the primary thread.
     * @return handle that unregisters
     */
    fun onTick(handler: TickHandler): AutoCloseable
}

fun interface TickHandler {
    fun onTick(tick: Long)
}
