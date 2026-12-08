package io.kottie.core.inventory

import io.kottie.api.inventory.InventorySnapshot
import io.kottie.api.inventory.ItemStackSnapshot
import io.kottie.api.inventory.Menu
import io.kottie.api.inventory.MenuClickContext
import io.kottie.api.inventory.MenuClickHandler
import io.kottie.api.inventory.MenuClickResult
import io.kottie.api.inventory.MenuClickType
import io.kottie.api.inventory.MenuService
import io.kottie.api.text.Text
import io.kottie.api.text.TextComponent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class DefaultMenuService : MenuService {

    private class MenuImpl(
        override val id: String,
        override val title: TextComponent,
        override val size: Int
    ) : Menu {
        private val slots = arrayOfNulls<ItemStackSnapshot>(size)
        private val handlers = CopyOnWriteArrayList<MenuClickHandler>()

        override fun item(slot: Int): ItemStackSnapshot? =
            slots.getOrNull(slot)

        override fun setItem(slot: Int, item: ItemStackSnapshot?) {
            require(slot in 0 until size) { "slot out of range: $slot" }
            slots[slot] = item
        }

        override fun clear() {
            for (i in slots.indices) slots[i] = null
        }

        override fun onClick(handler: MenuClickHandler) {
            handlers.add(handler)
        }

        override fun clickHandlers(): List<MenuClickHandler> = handlers.toList()

        override fun snapshot(): InventorySnapshot =
            InventorySnapshot(
                title = title.plain(),
                size = size,
                contents = slots.toList()
            )
    }

    private val menus = ConcurrentHashMap<String, MenuImpl>()
    private val openByPlayer = ConcurrentHashMap<UUID, String>()

    override fun create(id: String, title: TextComponent, size: Int): Menu {
        require(id.isNotBlank())
        require(size in 9..54 && size % 9 == 0) { "menu size must be 9..54 and divisible by 9" }
        val menu = MenuImpl(id, title, size)
        menus[id] = menu
        return menu
    }

    override fun create(id: String, title: String, size: Int): Menu =
        create(id, Text.text(title), size)

    override fun get(id: String): Menu? = menus[id]

    override fun remove(id: String): Boolean {
        openByPlayer.entries.removeIf { it.value == id }
        return menus.remove(id) != null
    }

    override fun open(playerId: UUID, menu: Menu): Boolean {
        if (!menus.containsKey(menu.id) && menu is MenuImpl) {
            menus[menu.id] = menu
        }
        if (!menus.containsKey(menu.id)) return false
        openByPlayer[playerId] = menu.id
        return true
    }

    override fun open(playerId: UUID, menuId: String): Boolean {
        val menu = menus[menuId] ?: return false
        return open(playerId, menu)
    }

    override fun close(playerId: UUID) {
        openByPlayer.remove(playerId)
    }

    override fun openMenu(playerId: UUID): Menu? =
        openByPlayer[playerId]?.let { menus[it] }

    override fun handleClick(
        playerId: UUID,
        slot: Int,
        clickType: MenuClickType,
        currentItem: ItemStackSnapshot?,
        cursorItem: ItemStackSnapshot?
    ): MenuClickResult {
        val menuId = openByPlayer[playerId] ?: return MenuClickResult(false, false, null)
        val menu = menus[menuId] ?: return MenuClickResult(false, false, null)
        var cancelled = false
        var close = false
        val ctx = object : MenuClickContext {
            override val playerId: UUID = playerId
            override val slot: Int = slot
            override val clickType: MenuClickType = clickType
            override val currentItem: ItemStackSnapshot? = currentItem ?: menu.item(slot)
            override val cursorItem: ItemStackSnapshot? = cursorItem
            override val menu: Menu = menu
            override fun cancel() { cancelled = true }
            override val isCancelled: Boolean get() = cancelled
            override fun close() { close = true }
            override val shouldClose: Boolean get() = close
        }
        for (handler in menu.clickHandlers()) {
            try {
                handler.onClick(ctx)
            } catch (_: Throwable) {
                // isolation
            }
        }
        if (close) {
            openByPlayer.remove(playerId)
        }
        return MenuClickResult(cancelled = cancelled, close = close, menuId = menuId)
    }
}
