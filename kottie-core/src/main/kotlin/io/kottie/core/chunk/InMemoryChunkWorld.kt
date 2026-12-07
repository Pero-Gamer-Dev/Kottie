package io.kottie.core.chunk

import io.kottie.api.chunk.ChunkPos
import io.kottie.api.chunk.ChunkService
import io.kottie.api.chunk.ChunkView
import io.kottie.api.chunk.WorldAccess
import io.kottie.api.chunk.WorldAccessService
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class SimpleChunkView(
    override val pos: ChunkPos,
    override var isLoaded: Boolean = true,
    override var ticketLevel: Int = 22
) : ChunkView

class InMemoryChunkService(
    private val worldName: String
) : ChunkService {
    private val loaded = ConcurrentHashMap<Long, SimpleChunkView>()

    private fun key(x: Int, z: Int): Long = (x.toLong() shl 32) xor (z.toLong() and 0xffffffffL)

    override fun isLoaded(pos: ChunkPos): Boolean =
        pos.worldName == worldName && loaded.containsKey(key(pos.x, pos.z))

    override fun getIfLoaded(pos: ChunkPos): ChunkView? =
        if (pos.worldName != worldName) null else loaded[key(pos.x, pos.z)]

    override fun requestLoad(pos: ChunkPos): Boolean {
        if (pos.worldName != worldName) return false
        loaded.computeIfAbsent(key(pos.x, pos.z)) { SimpleChunkView(pos) }
        return true
    }

    override fun requestUnload(pos: ChunkPos): Boolean {
        if (pos.worldName != worldName) return false
        return loaded.remove(key(pos.x, pos.z)) != null
    }

    override fun loadedChunks(worldName: String): Collection<ChunkView> =
        if (worldName != this.worldName) emptyList() else loaded.values.toList()
}

class InMemoryWorldAccess(
    override val name: String,
    override val uid: UUID = UUID.randomUUID()
) : WorldAccess {
    private val chunks = InMemoryChunkService(name)
    private val blocks = ConcurrentHashMap<String, String>()

    private fun bkey(x: Int, y: Int, z: Int) = "$x:$y:$z"

    override fun chunkService(): ChunkService = chunks

    override fun getBlockType(x: Int, y: Int, z: Int): String? {
        val pos = ChunkPos(name, x shr 4, z shr 4)
        if (!chunks.isLoaded(pos)) return null
        return blocks[bkey(x, y, z)] ?: "minecraft:air"
    }

    override fun setBlockType(x: Int, y: Int, z: Int, typeId: String): Boolean {
        val pos = ChunkPos(name, x shr 4, z shr 4)
        if (!chunks.requestLoad(pos)) return false
        blocks[bkey(x, y, z)] = typeId
        return true
    }
}

class InMemoryWorldAccessService(
    defaultWorld: String = "world"
) : WorldAccessService {
    private val map = ConcurrentHashMap<String, WorldAccess>()

    init {
        map[defaultWorld.lowercase()] = InMemoryWorldAccess(defaultWorld)
    }

    fun add(world: WorldAccess) {
        map[world.name.lowercase()] = world
    }

    override fun worlds(): Collection<WorldAccess> = map.values.toList()

    override fun get(name: String): WorldAccess? = map[name.lowercase()]
}
