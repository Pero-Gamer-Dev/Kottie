package io.kottie.core.plugin.descriptor

import io.kottie.api.plugin.PluginDescription
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor

class DescriptorParseException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)

class DescriptorValidationException(message: String) : RuntimeException(message)

interface PluginDescriptorParser {
    fun supports(fileName: String): Boolean
    fun parse(input: String): PluginDescription
}

/**
 * Descriptor parser using SnakeYAML SafeConstructor (K301-12, K301-13).
 *
 * Bounded input, duplicate-key detection via map construction, typed validation
 * for id/version/main/dependencies. Rejects oversized descriptors and unsafe constructs.
 */
class KottieYamlDescriptorParser(
    private val maxBytes: Int = MAX_DESCRIPTOR_BYTES,
    private val maxLines: Int = MAX_LINES,
    private val maxListItems: Int = MAX_LIST_ITEMS
) : PluginDescriptorParser {

    override fun supports(fileName: String): Boolean {
        val n = fileName.lowercase()
        return n == "plugin.kottie" || n == "plugin.yml" || n.endsWith(".kottie")
    }

    override fun parse(input: String): PluginDescription {
        if (input.length > maxBytes) {
            throw DescriptorValidationException(
                "descriptor exceeds maximum size of $maxBytes bytes (${input.length})"
            )
        }
        val lines = input.lines()
        if (lines.size > maxLines) {
            throw DescriptorValidationException(
                "descriptor exceeds maximum of $maxLines lines (${lines.size})"
            )
        }

        val options = LoaderOptions().apply {
            codePointLimit = maxBytes
            maxAliasesForCollections = 50
            nestingDepthLimit = 16
            isAllowDuplicateKeys = false
        }
        // SafeConstructor(options) carries LoaderOptions limits.
        // Explicit type arg Any avoids Kotlin inferring load<T>() as Void
        // (ClassCastException: LinkedHashMap cannot be cast to Void).
        val yaml = Yaml(SafeConstructor(options))
        val loaded: Any? = try {
            yaml.load<Any>(input)
        } catch (t: Throwable) {
            throw DescriptorParseException("YAML parse failed: ${t.message}", t)
        }

        if (loaded == null) {
            throw DescriptorParseException("empty descriptor")
        }
        if (loaded !is Map<*, *>) {
            throw DescriptorParseException("descriptor root must be a mapping, got ${loaded::class.simpleName}")
        }

        @Suppress("UNCHECKED_CAST")
        val map = normalizeMap(loaded as Map<Any?, Any?>)
        return toDescription(map, maxListItems)
    }

    private fun normalizeMap(raw: Map<Any?, Any?>): Map<String, Any> {
        val out = linkedMapOf<String, Any>()
        for ((k, v) in raw) {
            val key = k?.toString()?.trim()?.lowercase()
                ?: throw DescriptorParseException("null key in descriptor")
            if (out.containsKey(key)) {
                throw DescriptorValidationException("duplicate key '$key'")
            }
            out[key] = when (v) {
                null -> ""
                is Map<*, *> -> v // nested not used by schema but retained
                is List<*> -> v.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
                is Number, is Boolean -> v.toString()
                else -> v.toString().trim()
            }
        }
        return out
    }

    companion object {
        const val MAX_DESCRIPTOR_BYTES = 64 * 1024
        const val MAX_LINES = 2_000
        const val MAX_LIST_ITEMS = 256

        private val ID_PATTERN = Regex("^[a-z0-9][a-z0-9_-]{0,63}$")
        private val MAIN_CLASS = Regex("^[A-Za-z_][\\w]*(\\.[A-Za-z_][\\w]*)*$")
        private val VERSION_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._+-]{0,63}$")

        fun toDescription(map: Map<String, Any>, maxListItems: Int = MAX_LIST_ITEMS): PluginDescription {
            fun scalar(key: String): String? = map[key]?.let {
                when (it) {
                    is String -> it
                    is List<*> -> it.firstOrNull()?.toString()
                    else -> it.toString()
                }
            }

            fun list(key: String): List<String> {
                val v = map[key] ?: return emptyList()
                val items = when (v) {
                    is List<*> -> v.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
                    is String -> v.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    else -> emptyList()
                }
                if (items.size > maxListItems) {
                    throw DescriptorValidationException(
                        "list for '$key' exceeds maximum of $maxListItems items"
                    )
                }
                return items
            }

            val rawId = scalar("id") ?: scalar("name")?.lowercase()?.replace(' ', '-')
                ?: throw DescriptorParseException("descriptor missing id/name")
            val id = rawId.trim().lowercase()
            if (id.isBlank()) throw DescriptorValidationException("plugin id blank")
            if (!ID_PATTERN.matches(id)) {
                throw DescriptorValidationException(
                    "invalid plugin id '$id': must match [a-z0-9][a-z0-9_-]{0,63}"
                )
            }

            val name = scalar("name") ?: id
            val version = (scalar("version") ?: "0.0.0").trim()
            if (!VERSION_PATTERN.matches(version)) {
                throw DescriptorValidationException("invalid version string: $version")
            }

            val main = scalar("main")?.trim()
            if (main != null && !MAIN_CLASS.matches(main)) {
                throw DescriptorValidationException("invalid main class name: $main")
            }

            val depend = list("depend").distinct()
            val soft = (list("softdepend") + list("soft-depend")).distinct()
            val loadBefore = (list("loadbefore") + list("load-before")).distinct()
            if (id in depend || id in soft) {
                throw DescriptorValidationException("plugin cannot depend on itself: $id")
            }

            return PluginDescription(
                id = id,
                name = name,
                version = version,
                mainClass = main,
                authors = (list("authors") + list("author")).distinct(),
                depend = depend,
                softDepend = soft,
                loadBefore = loadBefore,
                description = scalar("description") ?: "",
                apiVersion = scalar("api-version") ?: scalar("apiversion")
            )
        }
    }
}

class KottiePropertiesDescriptorParser : PluginDescriptorParser {
    override fun supports(fileName: String): Boolean =
        fileName.lowercase() == "kottie-plugin.properties" ||
            fileName.lowercase().endsWith(".properties")

    override fun parse(input: String): PluginDescription {
        if (input.length > KottieYamlDescriptorParser.MAX_DESCRIPTOR_BYTES) {
            throw DescriptorValidationException("descriptor exceeds maximum size")
        }
        val map = linkedMapOf<String, Any>()
        for ((idx, raw) in input.lines().withIndex()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            val eq = line.indexOf('=')
            if (eq <= 0) {
                throw DescriptorParseException("malformed properties line ${idx + 1}")
            }
            val key = line.substring(0, eq).trim().lowercase()
            if (map.containsKey(key)) {
                throw DescriptorValidationException("duplicate key '$key'")
            }
            map[key] = line.substring(eq + 1).trim()
        }
        return KottieYamlDescriptorParser.toDescription(map)
    }
}
