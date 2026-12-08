package io.kottie.adapter.paper

import io.kottie.api.inventory.InventoryService
import io.kottie.api.inventory.InventorySnapshot
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Host-backed [InventoryService]. Snapshots come from the live server via lambdas.
 */
class PaperInventoryService(
    private val snapshotOf: (UUID) -> InventorySnapshot?,
    private val applyTo: (UUID, InventorySnapshot) -> Boolean
) : InventoryService {

    /** Optional last-known snapshots for offline / failed host reads. */
    private val lastKnown = ConcurrentHashMap<UUID, InventorySnapshot>()

    override fun snapshotPlayerInventory(playerId: UUID): InventorySnapshot? {
        val live = snapshotOf(playerId)
        if (live != null) lastKnown[playerId] = live
        return live ?: lastKnown[playerId]
    }

    override fun applyPlayerInventory(playerId: UUID, snapshot: InventorySnapshot): Boolean {
        val ok = applyTo(playerId, snapshot)
        if (ok) lastKnown[playerId] = snapshot
        return ok
    }

    fun clearCache(playerId: UUID) {
        lastKnown.remove(playerId)
    }
}
