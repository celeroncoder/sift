package dev.khushal.sift.classify

import org.json.JSONArray
import org.json.JSONObject

/**
 * RCS business messages arrive as JSON "rich cards" instead of plain text. This pulls the
 * human-readable parts (title, description, text) out in reading order.
 */
object RichCard {
    private val readable = setOf("title", "description", "text", "body", "message")

    fun text(json: String): String? {
        val root = runCatching {
            val t = json.trim()
            if (t.startsWith("[")) JSONArray(t) else JSONObject(t)
        }.getOrNull() ?: return null
        val out = mutableListOf<String>()
        walk(root, out)
        return out.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n").ifEmpty { null }
    }

    private fun walk(node: Any?, out: MutableList<String>) {
        when (node) {
            is JSONObject -> {
                // Readable fields first, so a card's title comes before its buttons.
                readable.forEach { k -> (node.opt(k) as? String)?.let(out::add) }
                node.keys().forEach { k -> if (node.opt(k) !is String) walk(node.opt(k), out) }
            }
            is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i), out)
        }
    }
}
