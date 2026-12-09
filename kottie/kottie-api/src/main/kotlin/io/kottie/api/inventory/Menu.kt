package io.kottie.api.inventory

import io.kottie.api.text.TextComponent
import java.util.UUID

/**
 * Click type for menu interactions (host maps from Bukkit ClickType).
 */
enum class MenuClickType {
    LEFT,
    RIGHT,
    SHIFT_LEFT,
    SHIFT_RIGHT,
    MIDDLE,
    NUMBER_KEY,
    DOUBLE_CLICK,
    DROP,
    CONTROL_DROP,
    UNKNOWN
}

/**
 * Context for a single menu click. Handlers should not block.
 */
interface MenuClickContext {
    val playerId: UUID
    val slot: Int
    val clickType: MenuClickType
    val currentItem: ItemStackSnapshot?
    val cursorItem: ItemStackSnapshot?
    val menu: Menu

    /** Cancel the underlying inventory click (host applies). */
    fun cancel()

    val isCancelled: Boolean

    /** Close this menu for the player after the handler returns. */
    fun close()

    val shouldClose: Boolean
}

fun interface MenuClickHandler {
    fun onClick(ctx: MenuClickContext)
}

/**
 * Chest-style menu definition (size typically 9..54, multiple of 9).
 */
interface Menu {
    val id: String
    val title: TextComponent
    val size: Int

    fun item(slot: Int): ItemStackSnapshot?
    fun setItem(slot: Int, item: ItemStackSnapshot?)
    fun clear()

    fun onClick(handler: MenuClickHandler)
    fun clickHandlers(): List<MenuClickHandler>

    /**
     * Snapshot of current contents (for host open).
     */
    fun snapshot(): InventorySnapshot
}

interface MenuService {
    /**
     * Create a menu. [size] should be 9..54 and divisible by 9 for chest UIs.
     */
    fun create(id: String, title: TextComponent, size: Int = 27): Menu

    fun create(id: String, title: String, size: Int = 27): Menu

    fun get(id: String): Menu?

    fun remove(id: String): Boolean

    /**
     * Open [menu] for [playerId]. Host must display the inventory;
     * in-memory service only tracks open state.
     */
    fun open(playerId: UUID, menu: Menu): Boolean

    fun open(playerId: UUID, menuId: String): Boolean

    fun close(playerId: UUID)

    fun openMenu(playerId: UUID): Menu?

    /**
     * Dispatch a click from the host into menu handlers.
     */
    fun handleClick(
        playerId: UUID,
        slot: Int,
        clickType: MenuClickType,
        currentItem: ItemStackSnapshot? = null,
        cursorItem: ItemStackSnapshot? = null
    ): MenuClickResult
}

data class MenuClickResult(
    val cancelled: Boolean,
    val close: Boolean,
    val menuId: String?
)
