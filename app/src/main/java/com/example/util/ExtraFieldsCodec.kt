package com.example.util

/**
 * Pure-Kotlin serializer/deserializer for per-contact extra Excel/CSV columns
 * (e.g., city, order_id, amount). Avoids org.json stubs during JVM unit tests.
 */
object ExtraFieldsCodec {
    private const val ENTRY_SEP = '\u001E' // ASCII Record Separator
    private const val KV_SEP = '\u001F'    // ASCII Unit Separator

    fun encode(fields: Map<String, String>): String {
        if (fields.isEmpty()) return ""
        return fields.entries
            .mapNotNull { (rawKey, rawVal) ->
                val k = rawKey.trim().lowercase().replace(Regex("\\s+"), "_")
                val v = rawVal.trim()
                if (k.isEmpty() || v.isEmpty()) null
                else "${sanitize(k)}$KV_SEP${sanitize(v)}"
            }
            .joinToString(ENTRY_SEP.toString())
    }

    fun decode(encoded: String): Map<String, String> {
        if (encoded.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        encoded.split(ENTRY_SEP).forEach { entry ->
            val idx = entry.indexOf(KV_SEP)
            if (idx > 0) {
                val k = entry.substring(0, idx).trim()
                val v = entry.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    map[k] = v
                }
            }
        }
        return map
    }

    fun formatSummary(encoded: String, maxItems: Int = 3): String {
        val map = decode(encoded)
        if (map.isEmpty()) return ""
        return map.entries.take(maxItems).joinToString(" • ") { (k, v) ->
            val label = k.replace('_', ' ').replaceFirstChar { it.uppercase() }
            "$label: $v"
        }
    }

    private fun sanitize(value: String): String {
        return value.replace(ENTRY_SEP, ' ').replace(KV_SEP, ' ')
    }
}
