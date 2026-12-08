package io.kottie.core.command

import io.kottie.api.command.CommandContext
import io.kottie.api.command.CommandExecutor
import io.kottie.api.command.CommandManager
import io.kottie.api.command.CommandMeta
import io.kottie.api.command.CommandResult
import io.kottie.api.command.RegisteredCommand
import io.kottie.api.command.TabCompleter
import io.kottie.api.permission.PermissionService
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DefaultCommandManager(
    private val permissions: PermissionService? = null
) : CommandManager {

    private data class Reg(
        override val meta: CommandMeta,
        override val executor: CommandExecutor,
        override val tabCompleter: TabCompleter?
    ) : RegisteredCommand

    private val byName = ConcurrentHashMap<String, Reg>()

    override fun register(
        meta: CommandMeta,
        executor: CommandExecutor,
        tabCompleter: TabCompleter?
    ): RegisteredCommand {
        require(meta.name.isNotBlank()) { "command name blank" }
        val reg = Reg(meta, executor, tabCompleter)
        byName[meta.name.lowercase()] = reg
        meta.aliases.forEach { byName[it.lowercase()] = reg }
        return reg
    }

    override fun unregister(name: String): Boolean {
        val reg = byName.remove(name.lowercase()) ?: return false
        byName.entries.removeIf { it.value === reg }
        return true
    }

    override fun get(name: String): RegisteredCommand? = byName[name.lowercase()]

    override fun commands(): Collection<RegisteredCommand> =
        byName.values.distinctBy { it.meta.name }

    override fun knownCommands(): Map<String, RegisteredCommand> = byName.toMap()

    override fun parse(
        rawInput: String,
        senderId: UUID?,
        senderName: String,
        isPlayer: Boolean
    ): CommandContext? {
        val trimmed = rawInput.trim().removePrefix("/")
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(Regex("\\s+"))
        val label = parts.first()
        val args = parts.drop(1)
        return CommandContext(senderId, senderName, isPlayer, label, args, trimmed)
    }

    override fun tabComplete(
        rawInput: String,
        senderId: UUID?,
        senderName: String,
        isPlayer: Boolean
    ): List<String> {
        val trimmed = rawInput.trimStart().removePrefix("/")
        val endsWithSpace = rawInput.endsWith(" ")
        val parts = if (trimmed.isEmpty()) emptyList() else trimmed.split(Regex("\\s+"))
        if (parts.isEmpty() || (parts.size == 1 && !endsWithSpace)) {
            val prefix = parts.firstOrNull()?.lowercase() ?: ""
            return knownCommands().keys
                .filter { it.startsWith(prefix) }
                .sorted()
                .distinct()
        }
        val label = parts.first()
        val reg = byName[label.lowercase()] ?: return emptyList()
        val args = if (endsWithSpace) parts.drop(1) + "" else parts.drop(1)
        val ctx = CommandContext(senderId, senderName, isPlayer, label, args, trimmed)
        return reg.tabCompleter?.complete(ctx).orEmpty()
    }

    override suspend fun dispatch(ctx: CommandContext): CommandResult {
        val reg = byName[ctx.label.lowercase()] ?: return CommandResult.UNKNOWN
        val perm = reg.meta.permission
        if (perm != null && permissions != null) {
            val senderId = ctx.senderId
            val allowed = if (senderId != null) {
                permissions.has(senderId, perm)
            } else {
                permissions.has(ctx.senderName, perm)
            }
            if (!allowed) return CommandResult.NO_PERMISSION
        }
        return try {
            reg.executor.execute(ctx)
        } catch (_: Throwable) {
            CommandResult.FAILURE
        }
    }
}
