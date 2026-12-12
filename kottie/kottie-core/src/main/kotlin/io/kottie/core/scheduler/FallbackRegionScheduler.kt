package io.kottie.core.scheduler

import io.kottie.api.scheduler.EntityRegionBridge
import io.kottie.api.scheduler.EntityRegionRef
import io.kottie.api.scheduler.RegionScheduler
import io.kottie.api.scheduler.ServerScheduler
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Region scheduler that falls back to the server thread (Paper) or a global
 * executor (tests). Tracks entity→region affinity for Folia-style APIs.
 * Hosts on Folia should supply a real region implementation.
 */
class FallbackRegionScheduler(
    private val serverScheduler: ServerScheduler
) : RegionScheduler, EntityRegionBridge {

    private val delayed = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "kottie-region-delay").apply { isDaemon = true }
    }

    private val entityRegions = ConcurrentHashMap<UUID, EntityRegionRef>()

    override fun execute(worldName: String, blockX: Int, blockZ: Int, task: () -> Unit) {
        runOnServer(task)
    }

    override fun executeGlobal(task: () -> Unit) {
        runOnServer(task)
    }

    private fun runOnServer(task: () -> Unit) {
        val mem = serverScheduler as? InMemoryServerScheduler
        if (mem != null) {
            // Deterministic for tests / in-memory runtime
            mem.executeOnServerThreadAndWait(task)
        } else {
            serverScheduler.executeOnServerThread(task)
        }
    }

    override fun runDelayed(
        worldName: String,
        blockX: Int,
        blockZ: Int,
        delayTicks: Long,
        task: () -> Unit
    ) {
        val ms = delayTicks.coerceAtLeast(0) * 50
        delayed.schedule({
            serverScheduler.executeOnServerThread(task)
        }, ms, TimeUnit.MILLISECONDS)
    }

    override fun executeForEntity(entityId: UUID, task: () -> Unit) {
        val ref = entityRegions[entityId]
        if (ref != null) {
            execute(ref.worldName, ref.blockX, ref.blockZ, task)
        } else {
            executeGlobal(task)
        }
    }

    override fun runDelayedForEntity(entityId: UUID, delayTicks: Long, task: () -> Unit) {
        val ref = entityRegions[entityId]
        if (ref != null) {
            runDelayed(ref.worldName, ref.blockX, ref.blockZ, delayTicks, task)
        } else {
            val ms = delayTicks.coerceAtLeast(0) * 50
            delayed.schedule({
                serverScheduler.executeOnServerThread(task)
            }, ms, TimeUnit.MILLISECONDS)
        }
    }

    override fun runAtFixedRateForEntity(
        entityId: UUID,
        delayTicks: Long,
        periodTicks: Long,
        task: () -> Unit
    ): AutoCloseable {
        val cancelled = AtomicBoolean(false)
        val delayMs = delayTicks.coerceAtLeast(0) * 50
        val periodMs = periodTicks.coerceAtLeast(1) * 50
        val future: ScheduledFuture<*> = delayed.scheduleAtFixedRate({
            if (cancelled.get()) return@scheduleAtFixedRate
            executeForEntity(entityId, task)
        }, delayMs, periodMs, TimeUnit.MILLISECONDS)
        return AutoCloseable {
            cancelled.set(true)
            future.cancel(false)
        }
    }

    // --- EntityRegionBridge ---

    override fun bind(entityId: UUID, worldName: String, blockX: Int, blockZ: Int) {
        entityRegions[entityId] = EntityRegionRef(entityId, worldName, blockX, blockZ)
    }

    override fun unbind(entityId: UUID) {
        entityRegions.remove(entityId)
    }

    override fun locationOf(entityId: UUID): EntityRegionRef? = entityRegions[entityId]

    override fun teleport(entityId: UUID, worldName: String, x: Double, y: Double, z: Double): Boolean {
        val bx = x.toInt().let { if (x < 0 && x != it.toDouble()) it - 1 else it }
        val bz = z.toInt().let { if (z < 0 && z != it.toDouble()) it - 1 else it }
        // Update affinity to destination, then run on that region
        bind(entityId, worldName, bx, bz)
        var ok = false
        execute(worldName, bx, bz) {
            ok = true
        }
        return ok
    }

    fun shutdown() {
        delayed.shutdownNow()
        entityRegions.clear()
    }
}
