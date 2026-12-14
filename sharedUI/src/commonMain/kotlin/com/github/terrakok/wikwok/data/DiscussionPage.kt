package com.github.terrakok.wikwok.data

data class DiscussionBlock(val text: String, val heading: Boolean = false, val indent: Int = 0)
data class DiscussionPage(val url: String, val blocks: List<DiscussionBlock>)

// Render a limited, read-only subset of MediaWiki HTML as native text.
internal fun parseDiscussionHtml(html: String): List<DiscussionBlock> {
    val out = mutableListOf<DiscussionBlock>()
    val buffer = StringBuilder()
    val tokens = Regex("<!--[\\s\\S]*?-->|<[^>]+>|[^<]+|<")
    val tagPattern = Regex("^<(/?)([A-Za-z][A-Za-z0-9:-]*)")
    val headingPattern = Regex("h[1-6]")
    val skip = mutableListOf<String>()
    val skipped = setOf("script", "style", "table", "figure", "noscript", "svg", "sup")
    var heading = false
    var indent = 0
    fun flush() {
        val text = decodeEntities(buffer.toString()).replace(Regex("[ \\t\\r\\n]+"), " ").trim()
        buffer.clear()
        if (text.isNotEmpty()) out.add(DiscussionBlock(text, heading, indent.coerceIn(0, 4)))
    }
    tokens.findAll(html).forEach { match ->
        val raw = match.value
        val tag = tagPattern.find(raw)
        if (tag == null) {
            if (skip.isEmpty() && !raw.startsWith("<!--")) buffer.append(raw)
        } else {
            val name = tag.groupValues[2].lowercase()
            val closing = tag.groupValues[1] == "/"
            if (skip.isNotEmpty()) {
                if (closing && skip.last() == name) skip.removeAt(skip.lastIndex)
                else if (!closing && name in skipped && !raw.endsWith("/>")) skip.add(name)
            } else if (!closing && name in skipped) {
                flush()
                if (!raw.endsWith("/>")) skip.add(name)
            } else when {
                name.matches(headingPattern) -> { flush(); heading = !closing }
                name == "dd" || name == "blockquote" -> {
                    flush()
                    indent = (indent + if (closing) -1 else 1).coerceAtLeast(0)
                }
                name == "li" -> { flush(); if (!closing) buffer.append("• ") }
                name in setOf("p", "div", "br", "hr", "dt", "ul", "ol", "dl", "section") -> flush()
            }
        }
    }
    flush()
    return out
}

private fun decodeEntities(value: String): String =
    Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);").replace(value) { match ->
        val code = match.groupValues[1]
        when (code) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            "nbsp", "thinsp", "ensp", "emsp" -> " "
            "ndash" -> "–"
            "mdash" -> "—"
            "hellip" -> "…"
            "rsquo" -> "’"
            "lsquo" -> "‘"
            "rdquo" -> "”"
            "ldquo" -> "“"
            else -> {
                val n = when {
                    code.startsWith("#x") -> code.drop(2).toIntOrNull(16)
                    code.startsWith("#") -> code.drop(1).toIntOrNull()
                    else -> null
                }
                if (n != null && n in 32..0x10FFFF && n !in 0xD800..0xDFFF) {
                    if (n <= 0xFFFF) n.toChar().toString()
                    else {
                        val v = n - 0x10000
                        ((v shr 10) + 0xD800).toChar().toString() + ((v and 0x3FF) + 0xDC00).toChar()
                    }
                } else match.value
            }
        }
    }
