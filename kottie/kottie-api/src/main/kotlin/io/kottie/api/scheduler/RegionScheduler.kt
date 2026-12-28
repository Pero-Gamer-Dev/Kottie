package io.kottie.api.scheduler

import java.util.UUID

/**
 * Folia-oriented region scheduling. On non-Folia hosts, implementations may
 * fall back to [ServerScheduler.executeOnServerThread].
 *
 * Coordinates are block positions in a world identified by [worldName].
 */
interface RegionScheduler {
    fun execute(worldName: String, blockX: Int, blockZ: Int, task: () -> Unit)

    fun executeGlobal(task: () -> Unit)

    /**
     * Run after [delayTicks] on the region that owns the location.
     */
    fun runDelayed(worldName: String, blockX: Int, blockZ: Int, delayTicks: Long, task: () -> Unit)

    /**
     * Run on the region that currently owns [entityId] (Folia entity scheduler).
     * Fallback: global server thread.
     */
    fun executeForEntity(entityId: UUID, task: () -> Unit) {
        executeGlobal(task)
    }

    fun runDelayedForEntity(entityId: UUID, delayTicks: Long, task: () -> Unit) {
        executeGlobal {
            // default: no delay semantics in fallback beyond immediate global
            if (delayTicks <= 0) task() else task()
        }
    }

    /**
     * Schedule repeating work for an entity region until cancelled.
     * @return handle that cancels future runs
     */
    fun runAtFixedRateForEntity(
        entityId: UUID,
        delayTicks: Long,
        periodTicks: Long,
        task: () -> Unit
    ): AutoCloseable = AutoCloseable { }
}

/**
 * Entity-region bridge: host keeps UUID → region affinity up to date.
 */
interface EntityRegionBridge {
    /**
     * Notify that [entityId] is owned by the region containing [worldName]/blockX,blockZ).
     */
    fun bind(entityId: UUID, worldName: String, blockX: Int, blockZ: Int)

    fun unbind(entityId: UUID)

    fun locationOf(entityId: UUID): EntityRegionRef?

    /**
     * Teleport request executed on the **destination** region when possible.
     */
    fun teleport(entityId: UUID, worldName: String, x: Double, y: Double, z: Double): Boolean
}

data class EntityRegionRef(
    val entityId: UUID,
    val worldName: String,
    val blockX: Int,
    val blockZ: Int
)
