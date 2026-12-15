package com.github.terrakok.wikwok.data

import io.ktor.http.URLProtocol
import io.ktor.http.Url

internal fun isPublisherReaderUrl(value: String, source: EducationSource): Boolean {
    val host = source.feedHost ?: return false
    if (!source.isRss || value.length > 2000 || value.any { it.isWhitespace() || it == '\\' }) return false
    val authority = value.substringAfter("https://", "").substringBefore('/').substringBefore('?').substringBefore('#')
    if (authority != host && authority != "www.$host") return false
    return try {
        val url = Url(value)
        url.protocol == URLProtocol.HTTPS && (url.host == host || url.host == "www.$host")
    } catch (_: Exception) { false }
}

/**
 * Read visible editorial HTML only. No scripts, embedded JSON article bodies,
 * paywall workarounds, third-party proxies, or full-page text fallback.
 */
internal fun extractPublisherText(html: String, title: String): String? {
    if (html.length > 3_000_000 || html.isBlank()) return null
    if (Regex("""["']isAccessibleForFree["']\s*:\s*(false|["']false["'])""", RegexOption.IGNORE_CASE).containsMatchIn(html)) return null
    val token = Regex("""<!--[\s\S]*?-->|</?[A-Za-z][A-Za-z0-9:-]*(?:[^>"']|"[^"]*"|'[^']*')*>|[^<]+|<""")
    val tagPattern = Regex("""^<(/?)([A-Za-z][A-Za-z0-9:-]*)""")
    val attrs = Regex("""\b(class|id|itemprop)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
    val excluded = setOf("script", "style", "template", "noscript", "svg", "iframe", "nav", "aside", "footer", "form", "button", "figure", "figcaption", "header", "video", "audio", "object")
    val voidTags = setOf("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr")
    val noise = Regex("""(?:^|[\s_-])(related|recommended|recommendations|comments?|advertisement|advert|promo|social|share|newsletter|cookie|sidebar|navigation|paywall|subscription|subscribe|breadcrumb|sponsor|banner|captcha)(?:$|[\s_-])""", RegexOption.IGNORE_CASE)
    val body = Regex("""(?:^|[\s_-])(article[-_]+(?:body|content|text)|articlebody|post[-_]+content|entry[-_]+content|story[-_]+(?:body|content)|content[-_]+body|field[-_]+name[-_]+body|tm[-_]+article[-_]+body)(?:$|[\s_-])""", RegexOption.IGNORE_CASE)
    val hidden = Regex("""\s(?:hidden(?:\s|=|/?>)|aria-hidden\s*=\s*["']?true|inert(?:\s|=|/?>))|style\s*=\s*["'][^"']*(?:display\s*:\s*none|visibility\s*:\s*hidden)""", RegexOption.IGNORE_CASE)
    val blockTags = setOf("p", "h2", "h3", "h4", "h5", "h6", "li", "blockquote")
    data class Candidate(val priority: Int, val output: StringBuilder = StringBuilder())
    data class Frame(val tag: String, val skipped: Boolean, val candidate: Candidate? = null)
    val stack = mutableListOf<Frame>()
    val candidates = mutableListOf<Candidate>()
    val active = mutableListOf<Candidate>()
    var blocked = 0
    fun removeLastFrame() {
        val removed = stack.removeAt(stack.lastIndex)
        if (removed.skipped) blocked--
        removed.candidate?.let { active.remove(it) }
    }
    for (match in token.findAll(html)) {
        val raw = match.value
        if (raw.startsWith("<!--")) continue
        val found = tagPattern.find(raw)
        if (found == null) {
            if (blocked == 0 && active.isNotEmpty()) active.forEach { it.output.append(raw) }
            continue
        }
        val closing = found.groupValues[1].isNotEmpty()
        val tag = found.groupValues[2].lowercase()
        if (closing) {
            if (blocked == 0 && tag in blockTags) active.forEach { it.output.append("</").append(tag).append(">") }
            val index = stack.indexOfLast { it.tag == tag }
            if (index >= 0) while (stack.size > index) removeLastFrame()
            continue
        }
        val labels = attrs.findAll(raw).map { it.groupValues.drop(2).firstOrNull(String::isNotEmpty).orEmpty() }.joinToString(" ")
        val skip = tag in excluded || hidden.containsMatchIn(raw) || noise.containsMatchIn(labels)
        val priority = when {
            body.containsMatchIn(labels) -> 3
            tag == "article" -> 2
            tag == "main" -> 1
            else -> 0
        }
        val candidate = if (!skip && blocked == 0 && priority > 0 && candidates.size < 32) Candidate(priority).also {
            candidates.add(it); active.add(it)
        } else null
        if (blocked == 0 && !skip) {
            if (tag in blockTags || tag == "br") active.forEach { it.output.append("<").append(tag).append(">") }
            else if (tag in setOf("div", "section")) active.forEach { it.output.append(" ") }
        }
        if (tag !in voidTags && !raw.endsWith("/>")) {
            if (stack.size >= 512) return null
            stack.add(Frame(tag, skip, candidate))
            if (skip) blocked++
        } else candidate?.let { active.remove(it) }
    }
    val normalizedTitle = title.trim().lowercase()
    val readable = candidates.mapNotNull { c ->
        val blocks = parseDiscussionHtml(c.output.toString()).filter { it.text.isNotBlank() }
            .filterNot { it.text.trim().lowercase() == normalizedTitle }
        val paragraphs = blocks.filter { !it.heading && it.text.length >= 90 }
        val length = paragraphs.sumOf { it.text.length }
        if (length < 500 || paragraphs.size < 2) null
        else Triple(c.priority, length, blocks)
    }.maxWithOrNull(compareBy<Triple<Int, Int, List<DiscussionBlock>>> { it.first }.thenBy { it.second }) ?: return null
    return readable.third.joinToString("\n\n") { if (it.heading) "== " + it.text + " ==" else it.text }
}
