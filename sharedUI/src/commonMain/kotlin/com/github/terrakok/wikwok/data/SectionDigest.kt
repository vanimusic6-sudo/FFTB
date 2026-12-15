package com.github.terrakok.wikwok.data

import kotlin.math.ceil

internal data class DigestSection(val title: String?, val paragraphs: List<String>)

/**
 * Coverage-first compression. Short sections stay intact. Longer sections keep
 * their definition, important factual paragraphs and enough original text to
 * cover each subject. No global sentence or character limit.
 *
 * Selection is at paragraph level so examples, negation and context remain
 * adjacent. This is an extract, not a guarantee that every fact is retained.
 */
internal object SectionDigest {
    private val heading = Regex("^={2,6}\\s*(.*?)\\s*={2,6}$")
    private val appendix = Regex("^(references|notes|bibliography|external links|see also|further reading|citations|примечания|литература|ссылки|см\\. также|источники|библиография)$", RegexOption.IGNORE_CASE)
    private val factual = Regex("because|due to|consists of|causes|results in|was discovered|is used|although|however|may|not |only |потому|благодаря|вследствие|возникает|приводит|состоит|обусловлен|открыт|обнаружен|использу|однако|хотя|возможно|не |только |лишь ", RegexOption.IGNORE_CASE)
    private val citation = Regex("\\[(?:\\d+(?:\\s*[,–-]\\s*\\d+)*)\\]")
    private val whitespace = Regex("\\s+")
    private val generic = setOf("которые", "который", "является", "также", "этого", "других", "which", "their", "these", "those", "about", "other")

    internal fun parse(text: String): List<DigestSection> {
        val sections = mutableListOf<DigestSection>()
        var title: String? = null
        var skip = false
        var skippedDepth = 0
        val paragraphs = mutableListOf<String>()
        fun flush() {
            if (!skip && paragraphs.isNotEmpty()) sections += DigestSection(title, paragraphs.toList())
            paragraphs.clear()
        }
        // TextExtracts normally supplies a paragraph per line. Some external
        // providers use blank lines; joining nonblank lines would create walls.
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            val h = heading.matchEntire(line)?.groupValues?.get(1)
            if (h != null) {
                flush()
                title = h
                val depth = line.takeWhile { it == '=' }.length
                if (skippedDepth > 0 && depth <= skippedDepth) skippedDepth = 0
                if (appendix.matches(h) && skippedDepth == 0) skippedDepth = depth
                skip = skippedDepth > 0
            } else if (!skip && line.isNotBlank()) {
                val cleaned = whitespace.replace(citation.replace(line, ""), " ").trim()
                if (cleaned.isNotBlank()) paragraphs += cleaned
            }
        }
        flush()
        return sections
    }

    private fun tokens(text: String): Set<String> =
        text.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
            .split(' ').filter { it.length >= 4 && it !in generic }.toSet()

    private fun reduce(section: DigestSection): DigestSection {
        val ps = section.paragraphs
        val total = ps.sumOf { it.length }
        if (total <= 1800 || ps.size <= 2) return section
        val words = ps.map(::tokens)
        val selected = mutableSetOf(0)
        var chars = ps.first().length
        // Keep important explanatory and quantitative material, not just the
        // longest paragraph. Ignore only almost identical text.
        fun add(i: Int) {
            if (i in selected || selected.any { ps[i] == ps[it] }) return
            selected += i
            chars += ps[i].length
        }
        ps.indices.drop(1).forEach { i ->
            val p = ps[i]
            if (factual.containsMatchIn(p) || p.any { it.isDigit() }) {
                add(i)
                // Keep preceding context for qualifications and referential starts.
                if (p.startsWith("However", true) || p.startsWith("This ", true) ||
                    p.startsWith("It ", true) || p.startsWith("Однако", true) ||
                    p.startsWith("Это ", true) || p.startsWith("При этом", true)) add(i - 1)
            }
        }
        // Each substantial section retains at least 65% of its text, with
        // coverage spread through the section rather than concentrated at the start.
        val target = ceil(total * .65).toInt()
        val retainedWords = selected.flatMap { words[it] }.toSet()
        val remaining = ps.indices.filterNot { it in selected }.sortedByDescending { i ->
            val novelty = words[i].count { word -> word !in retainedWords }
            novelty.toDouble() / words[i].size.coerceAtLeast(1) +
                (if (i == ps.lastIndex) .25 else 0.0)
        }
        for (i in remaining) {
            if (chars >= target) break
            add(i)
        }
        return section.copy(paragraphs = selected.sorted().map { ps[it] })
    }

    fun summarize(text: String): List<DigestSection> = parse(text).map(::reduce)
}
