package io.kottie.api.text

/**
 * Adventure-style text components without depending on Adventure.
 * Hosts map [TextComponent] → net.kyori.adventure.text.Component (or legacy § strings).
 */

enum class NamedTextColor {
    BLACK, DARK_BLUE, DARK_GREEN, DARK_AQUA, DARK_RED, DARK_PURPLE,
    GOLD, GRAY, DARK_GRAY, BLUE, GREEN, AQUA, RED, LIGHT_PURPLE,
    YELLOW, WHITE
}

enum class TextDecoration {
    BOLD, ITALIC, UNDERLINED, STRIKETHROUGH, OBFUSCATED
}

enum class ClickAction {
    RUN_COMMAND,
    SUGGEST_COMMAND,
    OPEN_URL,
    COPY_TO_CLIPBOARD
}

enum class HoverAction {
    SHOW_TEXT
}

data class ClickEvent(
    val action: ClickAction,
    val value: String
)

data class HoverEvent(
    val action: HoverAction,
    val value: TextComponent
)

/**
 * Immutable styled text node. Prefer building via [text] / [Text.builder].
 */
data class TextComponent(
    val content: String = "",
    val color: NamedTextColor? = null,
    val decorations: Set<TextDecoration> = emptySet(),
    val clickEvent: ClickEvent? = null,
    val hoverEvent: HoverEvent? = null,
    val children: List<TextComponent> = emptyList()
) {
    fun append(other: TextComponent): TextComponent =
        copy(children = children + other)

    fun append(plain: String): TextComponent =
        append(TextComponent(content = plain))

    /** Flatten to legacy §-style string (lossy; no click/hover). */
    fun toLegacy(): String = buildString {
        fun walk(node: TextComponent) {
            node.color?.let { append('§').append(it.legacyCode) }
            if (TextDecoration.BOLD in node.decorations) append("§l")
            if (TextDecoration.ITALIC in node.decorations) append("§o")
            if (TextDecoration.UNDERLINED in node.decorations) append("§n")
            if (TextDecoration.STRIKETHROUGH in node.decorations) append("§m")
            if (TextDecoration.OBFUSCATED in node.decorations) append("§k")
            append(node.content)
            node.children.forEach { walk(it) }
        }
        walk(this@TextComponent)
    }

    /** Plain text only. */
    fun plain(): String = buildString {
        fun walk(node: TextComponent) {
            append(node.content)
            node.children.forEach { walk(it) }
        }
        walk(this@TextComponent)
    }

    companion object {
        fun empty(): TextComponent = TextComponent()
        fun of(content: String): TextComponent = TextComponent(content = content)
    }
}

private val NamedTextColor.legacyCode: Char
    get() = when (this) {
        NamedTextColor.BLACK -> '0'
        NamedTextColor.DARK_BLUE -> '1'
        NamedTextColor.DARK_GREEN -> '2'
        NamedTextColor.DARK_AQUA -> '3'
        NamedTextColor.DARK_RED -> '4'
        NamedTextColor.DARK_PURPLE -> '5'
        NamedTextColor.GOLD -> '6'
        NamedTextColor.GRAY -> '7'
        NamedTextColor.DARK_GRAY -> '8'
        NamedTextColor.BLUE -> '9'
        NamedTextColor.GREEN -> 'a'
        NamedTextColor.AQUA -> 'b'
        NamedTextColor.RED -> 'c'
        NamedTextColor.LIGHT_PURPLE -> 'd'
        NamedTextColor.YELLOW -> 'e'
        NamedTextColor.WHITE -> 'f'
    }

object Text {
    fun text(content: String): TextComponent = TextComponent(content = content)

    fun text(content: String, color: NamedTextColor): TextComponent =
        TextComponent(content = content, color = color)

    fun builder(content: String = ""): Builder = Builder(content)

    class Builder(private var content: String) {
        private var color: NamedTextColor? = null
        private val decorations = mutableSetOf<TextDecoration>()
        private var click: ClickEvent? = null
        private var hover: HoverEvent? = null
        private val children = mutableListOf<TextComponent>()

        fun color(c: NamedTextColor) = apply { color = c }
        fun decorate(d: TextDecoration) = apply { decorations.add(d) }
        fun bold() = decorate(TextDecoration.BOLD)
        fun italic() = decorate(TextDecoration.ITALIC)
        fun click(action: ClickAction, value: String) = apply {
            click = ClickEvent(action, value)
        }
        fun hoverText(value: TextComponent) = apply {
            hover = HoverEvent(HoverAction.SHOW_TEXT, value)
        }
        fun hoverText(plain: String) = hoverText(TextComponent(content = plain))
        fun append(child: TextComponent) = apply { children.add(child) }
        fun append(plain: String) = append(TextComponent(content = plain))
        fun build(): TextComponent = TextComponent(
            content = content,
            color = color,
            decorations = decorations.toSet(),
            clickEvent = click,
            hoverEvent = hover,
            children = children.toList()
        )
    }
}
