package io.kottie.core.server

import io.kottie.api.server.TickHandler
import io.kottie.api.server.TickService
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

class DefaultTickService(
    override val tpsTarget: Int = 20
) : TickService {
    private val tick = AtomicLong(0)
    private val handlers = CopyOnWriteArrayList<TickHandler>()
    private val frameTimesNanos = LongArray(20)
    private var frameIndex = 0
    private var lastFrameNanos = System.nanoTime()

    override val currentTick: Long get() = tick.get()

    override fun tps(): Double {
        val total = frameTimesNanos.sum()
        if (total <= 0L) return tpsTarget.toDouble()
        val avgNanos = total.toDouble() / frameTimesNanos.count { it > 0 }.coerceAtLeast(1)
        return (1_000_000_000.0 / avgNanos).coerceIn(0.0, tpsTarget * 1.5)
    }

    override fun onTick(handler: TickHandler): AutoCloseable {
        handlers.add(handler)
        return AutoCloseable { handlers.remove(handler) }
    }

    fun pulse() {
        val now = System.nanoTime()
        frameTimesNanos[frameIndex] = now - lastFrameNanos
        frameIndex = (frameIndex + 1) % frameTimesNanos.size
        lastFrameNanos = now
        val n = tick.incrementAndGet()
        for (h in handlers) {
            try {
                h.onTick(n)
            } catch (_: Throwable) {
            }
        }
    }
}
