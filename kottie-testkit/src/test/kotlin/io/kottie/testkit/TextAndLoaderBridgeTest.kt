package io.kottie.testkit

import io.kottie.adapter.paper.bridge.PaperHostBridge
import io.kottie.adapter.paper.bridge.RecordingComponentMessenger
import io.kottie.api.plugin.PluginDescription
import io.kottie.api.plugin.PluginState
import io.kottie.api.text.ClickAction
import io.kottie.api.text.NamedTextColor
import io.kottie.api.text.Text
import io.kottie.api.text.TextDecoration
import io.kottie.core.KottieRuntime
import io.kottie.core.plugin.DefaultPluginLoader
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class TextAndLoaderBridgeTest {

    @Test
    fun `text component legacy and plain`() {
        val c = Text.builder("Hello")
            .color(NamedTextColor.GREEN)
            .bold()
            .append(Text.text(" world", NamedTextColor.WHITE))
            .build()
        assertEquals("Hello world", c.plain())
        assertTrue(c.toLegacy().contains("Hello"))
        assertTrue(TextDecoration.BOLD in c.decorations)
    }

    @Test
    fun `text click event builder`() {
        val c = Text.builder("Click")
            .click(ClickAction.RUN_COMMAND, "/spawn")
            .hoverText("Go to spawn")
            .build()
        assertEquals(ClickAction.RUN_COMMAND, c.clickEvent?.action)
        assertEquals("/spawn", c.clickEvent?.value)
        assertEquals("Go to spawn", c.hoverEvent?.value?.plain())
    }

    @Test
    fun `plugin descriptor parse and loadBefore order`() {
        val loader = DefaultPluginLoader()
        val desc = loader.parseDescriptor(
            """
            id: economy
            name: Economy
            version: 1.2.3
            main: com.example.EconomyPlugin
            depend: core
            loadbefore: shop
            authors: Alice, Bob
            """.trimIndent()
        )
        assertEquals("economy", desc.id)
        assertEquals("1.2.3", desc.version)
        assertEquals(listOf("core"), desc.depend)
        assertEquals(listOf("shop"), desc.loadBefore)
        assertEquals(listOf("Alice", "Bob"), desc.authors)

        loader.register(PluginDescription("core", "Core", "1"))
        loader.register(desc)
        loader.register(PluginDescription("shop", "Shop", "1", depend = listOf("economy")))
        assertEquals(listOf("core", "economy", "shop"), loader.resolveLoadOrder())
    }

    @Test
    fun `discover uses factory on enable`() = runBlocking {
        val loader = DefaultPluginLoader()
        val created = AtomicReference<String?>(null)
        loader.addInstanceFactory { description, _ ->
            created.set(description.id)
            object {
                val id = description.id
            }
        }
        loader.discover(PluginDescription("demo", "Demo", "1"))
        assertEquals(PluginState.DISCOVERED, loader.get("demo")!!.state)
        assertTrue(loader.enable("demo"))
        assertEquals("demo", created.get())
        assertEquals(PluginState.ENABLED, loader.get("demo")!!.state)
    }

    @Test
    fun `paper host bridge starts runtime`() {
        val exec = Executors.newSingleThreadExecutor { r ->
            Thread(r, "paper-main").apply { isDaemon = true }
        }
        try {
            val sent = AtomicReference<String?>(null)
            val bridge = PaperHostBridge.create(
                mainThreadExecutor = exec,
                isPrimaryThread = { Thread.currentThread().name == "paper-main" },
                sendMessage = { _, msg -> sent.set(msg) },
                broadcast = {},
                hasPermission = { _, _ -> true }
            )
            val runtime = bridge.startRuntime()
            try {
                assertEquals("paper", runtime.scheduler.let {
                    // scheduler exists
                    bridge.adapter.serverName
                })
                bridge.messenger.send(UUID.randomUUID(), "hi")
                // async executor may lag
                Thread.sleep(50)
                assertEquals("hi", sent.get())
                assertNotNull(bridge.packetBridge)
                assertNotNull(bridge.componentMessenger)
            } finally {
                runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
            }
        } finally {
            exec.shutdownNow()
        }
    }

    @Test
    fun `recording component messenger`() {
        val m = RecordingComponentMessenger()
        val id = UUID.randomUUID()
        m.send(id, Text.text("Styled", NamedTextColor.RED))
        assertEquals(1, m.components.size)
        assertEquals("Styled", m.components[0].component.plain())
    }

    @Test
    fun `runtime still boots after 2_7 apis`() {
        val runtime = KottieRuntime.start()
        try {
            assertNotNull(runtime.plugins)
            assertNotNull(runtime.messenger)
        } finally {
            runBlocking { runtime.onDisable(Duration.ofSeconds(2)) }
        }
    }
}
