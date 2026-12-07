package io.kottie.core.plugin.descriptor

import io.kottie.api.plugin.PluginDescription

class DescriptorParseException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)

class DescriptorValidationException(message: String) : RuntimeException(message)

interface PluginDescriptorParser {
    fun supports(fileName: String): Boolean
    fun parse(input: String): PluginDescription
}

/**
 * Supports simple key:value and YAML-style block lists for plugin.kottie / plugin.yml.
 * Not a full YAML 1.1 engine — documents limitations honestly.
 */
class KottieYamlDescriptorParser : PluginDescriptorParser {
    override fun supports(fileName: String): Boolean {
        val n = fileName.lowercase()
        return n == "plugin.kottie" || n == "plugin.yml" || n.endsWith(".kottie")
    }

    override fun parse(input: String): PluginDescription {
        val map = linkedMapOf<String, Any>()
        val lines = input.lines()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) {
                i++
                continue
            }
            val idx = line.indexOf(':').let { if (it < 0) line.indexOf('=') else it }
            if (idx <= 0) {
                i++
                continue
            }
            val key = line.substring(0, idx).trim().lowercase()
            val rest = line.substring(idx + 1).trim()
            if (rest.isEmpty()) {
                // possible block list
                val list = mutableListOf<String>()
                var j = i + 1
                while (j < lines.size) {
                    val child = lines[j]
                    val trimmed = child.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                        j++
                        continue
                    }
                    if (trimmed.startsWith("-")) {
                        val item = trimmed.removePrefix("-").trim()
                            .removeSurrounding("\"").removeSurrounding("'")
                        if (item.isNotEmpty()) list.add(item)
                        j++
                    } else {
                        break
                    }
                }
                map[key] = list
                i = j
            } else {
                val value = rest.removeSurrounding("\"").removeSurrounding("'")
                map[key] = value
                i++
            }
        }
        return toDescription(map)
    }

    companion object {
        fun toDescription(map: Map<String, Any>): PluginDescription {
            fun scalar(key: String): String? = map[key]?.let {
                when (it) {
                    is String -> it
                    is List<*> -> it.firstOrNull()?.toString()
                    else -> it.toString()
                }
            }

            fun list(key: String): List<String> {
                val v = map[key] ?: return emptyList()
                return when (v) {
                    is List<*> -> v.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
                    is String -> v.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    else -> emptyList()
                }
            }

            val id = scalar("id") ?: scalar("name")?.lowercase()?.replace(' ', '-')
                ?: throw DescriptorParseException("descriptor missing id/name")
            if (id.isBlank()) throw DescriptorValidationException("plugin id blank")

            val name = scalar("name") ?: id
            val version = scalar("version") ?: "0.0.0"
            val main = scalar("main")
            if (main != null && !MAIN_CLASS.matches(main)) {
                throw DescriptorValidationException("invalid main class name: $main")
            }

            val depend = (list("depend")).distinct()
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
                authors = list("authors") + list("author"),
                depend = depend,
                softDepend = soft,
                loadBefore = loadBefore,
                description = scalar("description") ?: "",
                apiVersion = scalar("api-version") ?: scalar("apiversion")
            )
        }

        private val MAIN_CLASS = Regex("^[A-Za-z_][\\w]*(\\.[A-Za-z_][\\w]*)*$")
    }
}

class KottiePropertiesDescriptorParser : PluginDescriptorParser {
    override fun supports(fileName: String): Boolean =
        fileName.lowercase().endsWith(".properties")

    override fun parse(input: String): PluginDescription {
        val props = java.util.Properties()
        props.load(input.byteInputStream())
        val map = linkedMapOf<String, Any>()
        props.forEach { k, v -> map[k.toString().lowercase()] = v.toString() }
        return KottieYamlDescriptorParser.toDescription(map)
    }
}
