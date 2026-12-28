package io.kottie.api.chunk

import java.util.UUID

/**
 * Chunk coordinates in a world (block X/Z >> 4).
 */
data class ChunkPos(
    val worldName: String,
    val x: Int,
    val z: Int
) {
    fun containsBlock(blockX: Int, blockZ: Int): Boolean =
        blockX shr 4 == x && blockZ shr 4 == z
}

/**
 * Read-only chunk handle. Engines may expose heavier data behind this.
 */
interface ChunkView {
    val pos: ChunkPos
    val isLoaded: Boolean
    /** Inhabited time / ticket level if the engine tracks it. */
    val ticketLevel: Int get() = 0
}

/**
 * World chunk lifecycle as seen by plugins. Engines implement loading.
 */
interface ChunkService {
    fun isLoaded(pos: ChunkPos): Boolean
    fun getIfLoaded(pos: ChunkPos): ChunkView?

    /**
     * Request load. Returns false if the engine rejects (e.g. out of bounds).
     * Async engines may return true when the request is accepted, not when finished.
     */
    fun requestLoad(pos: ChunkPos): Boolean

    fun requestUnload(pos: ChunkPos): Boolean

    fun loadedChunks(worldName: String): Collection<ChunkView>
}

/**
 * Expanded world view beyond [io.kottie.api.world.WorldView].
 */
interface WorldAccess {
    val name: String
    val uid: UUID

    fun chunkService(): ChunkService

    /**
     * Block-type id at position (e.g. "minecraft:stone"), or null if unloaded/unknown.
     */
    fun getBlockType(x: Int, y: Int, z: Int): String?

    /**
     * Request block change. Engine enforces permissions/physics.
     */
    fun setBlockType(x: Int, y: Int, z: Int, typeId: String): Boolean
}

interface WorldAccessService {
    fun worlds(): Collection<WorldAccess>
    fun get(name: String): WorldAccess?
}
