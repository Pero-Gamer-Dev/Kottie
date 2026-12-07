package io.kottie.api.command

import java.util.UUID

/**
 * Platform-neutral command API. Hosts map this to Brigadier / Bukkit commands.
 */
data class CommandContext(
    val senderId: UUID?,
    val senderName: String,
    val isPlayer: Boolean,
    val label: String,
    val args: List<String>,
    val rawInput: String
) {
    fun arg(index: Int): String? = args.getOrNull(index)
}

enum class CommandResult {
    SUCCESS,
    FAILURE,
    NO_PERMISSION,
    USAGE,
    UNKNOWN
}

fun interface CommandExecutor {
    suspend fun execute(ctx: CommandContext): CommandResult
}

fun interface TabCompleter {
    fun complete(ctx: CommandContext): List<String>
}

data class CommandMeta(
    val name: String,
    val description: String = "",
    val usage: String = "",
    val permission: String? = null,
    val aliases: List<String> = emptyList()
)

interface RegisteredCommand {
    val meta: CommandMeta
    val executor: CommandExecutor
    val tabCompleter: TabCompleter?
}

/**
 * Bukkit-like command map surface.
 */
interface CommandManager {
    fun register(
        meta: CommandMeta,
        executor: CommandExecutor,
        tabCompleter: TabCompleter? = null
    ): RegisteredCommand

    fun unregister(name: String): Boolean
    fun get(name: String): RegisteredCommand?
    fun commands(): Collection<RegisteredCommand>

    /** All primary names and aliases → command. */
    fun knownCommands(): Map<String, RegisteredCommand>

    /**
     * Dispatch a command line (without leading slash).
     */
    suspend fun dispatch(ctx: CommandContext): CommandResult

    /**
     * Parse "label args..." into a context (no permission check).
     */
    fun parse(
        rawInput: String,
        senderId: UUID? = null,
        senderName: String = "console",
        isPlayer: Boolean = false
    ): CommandContext?

    /**
     * Tab-complete for a partial line (without leading slash).
     */
    fun tabComplete(
        rawInput: String,
        senderId: UUID? = null,
        senderName: String = "console",
        isPlayer: Boolean = false
    ): List<String>
}

/** Alias name for Paper-minded readers. */
typealias CommandMap = CommandManager
