package io.kottie.testkit

import io.kottie.api.inventory.ItemStackSnapshot
import io.kottie.api.inventory.ItemType
import io.kottie.api.inventory.MenuClickType
import io.kottie.api.text.NamedTextColor
import io.kottie.api.text.Text
import io.kottie.core.KottieRuntime
import io.kottie.core.scheduler.FallbackRegionScheduler
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class MenuAndFoliaTest {

    @Test
    fun `menu open click cancel and close`() {
        val runtime = KottieRuntime.start()
        try {
            val menu = runtime.menus.create(
                "shop",
                Text.text("Shop", NamedTextColor.GOLD),
                size = 27
            )
            menu.setItem(11, ItemStackSnapshot(ItemType("minecraft:diamond"), 1, displayName = "Buy"))
            val clicked = AtomicInteger(0)
            menu.onClick { ctx ->
                clicked.incrementAndGet()
                if (ctx.slot == 11) {
                    ctx.cancel()
                    ctx.close()
                }
            }
            val player = UUID.randomUUID()
            assertTrue(runtime.menus.open(player, menu))
            assertEquals("shop", runtime.menus.openMenu(player)?.id)

            val result = runtime.menus.handleClick(player, 11, MenuClickType.LEFT)
            assertTrue(result.cancelled)
            assertTrue(result.close)
            assertEquals(1, clicked.get())
            assertNull(runtime.menus.openMenu(player))
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }

    @Test
    fun `menu rejects invalid size`() {
        val runtime = KottieRuntime.start()
        try {
            assertThrows(IllegalArgumentException::class.java) {
                runtime.menus.create("bad", "X", size = 10)
            }
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }

    @Test
    fun `entity region bind and executeForEntity`() {
        val runtime = KottieRuntime.start()
        try {
            val entity = UUID.randomUUID()
            runtime.entityRegions.bind(entity, "world", 100, -200)
            val ref = runtime.entityRegions.locationOf(entity)
            assertNotNull(ref)
            assertEquals(100, ref!!.blockX)
            assertEquals(-200, ref.blockZ)

            val ran = AtomicBoolean(false)
            runtime.regions.executeForEntity(entity) { ran.set(true) }
            var spins = 0
            while (!ran.get() && spins++ < 40) Thread.sleep(25)
            assertTrue(ran.get())

            assertTrue(runtime.entityRegions.teleport(entity, "world", 0.5, 64.0, 0.5))
            val after = runtime.entityRegions.locationOf(entity)!!
            assertEquals(0, after.blockX)
            assertEquals(0, after.blockZ)

            runtime.entityRegions.unbind(entity)
            assertNull(runtime.entityRegions.locationOf(entity))
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }

    @Test
    fun `fixed rate entity task can cancel`() {
        val runtime = KottieRuntime.start()
        try {
            val entity = UUID.randomUUID()
            runtime.entityRegions.bind(entity, "world", 0, 0)
            val count = AtomicInteger(0)
            val handle = runtime.regions.runAtFixedRateForEntity(entity, 0, 1) {
                count.incrementAndGet()
            }
            Thread.sleep(120)
            handle.close()
            val atCancel = count.get()
            Thread.sleep(100)
            assertTrue(atCancel >= 1)
            // should not grow much after cancel
            assertTrue(count.get() <= atCancel + 2)
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }

    @Test
    fun `regions implements entity bridge on default runtime`() {
        val runtime = KottieRuntime.start()
        try {
            assertTrue(runtime.regions is FallbackRegionScheduler)
            assertSame(runtime.regions, runtime.entityRegions)
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }
}
