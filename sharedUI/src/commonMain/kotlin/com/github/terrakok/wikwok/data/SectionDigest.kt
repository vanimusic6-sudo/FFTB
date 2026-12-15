package com.github.terrakok.wikwok.data

internal data class DigestSection(val title: String?, val paragraphs: List<String>)

/** Keep all meaningful sections, but compress the wording and redundant sentences
 * inside every paragraph. No fixed limit for an entire article. */
internal object SectionDigest {
    private val heading = Regex("^={2,6}\\s*(.*?)\\s*={2,6}$")
    private val appendix = Regex("^(references|notes|bibliography|external links|see also|further reading|citations|примечания|литература|ссылки|см\\. также|источники|библиография)$", RegexOption.IGNORE_CASE)
    private val factual = Regex("because|due to|consists of|causes|results in|was discovered|is used|although|however|may|not |only |потому|благодаря|вследствие|возникает|приводит|состоит|обусловлен|открыт|обнаружен|использу|однако|хотя|возможно|не |только |лишь ", RegexOption.IGNORE_CASE)
    private val citation = Regex("\\[(?:\\d+(?:\\s*[,–-]\\s*\\d+)*)\\]")
    private val whitespace = Regex("\\s+")
    private val dependent = Regex("^(?:it|they|this|these|those|however|therefore|thus|although|for example|in contrast|он|она|оно|они|это|эти|однако|поэтому|также|например|при этом|в отличие)(?:\\s|[,.:;!?]|$)", RegexOption.IGNORE_CASE)
    private val uncertainty = Regex("(?<![\\p{L}])(?:not|never|only|except|may|might|unless|although|however|не|ни|лишь|только|кроме|если|хотя|однако|возможно|вероятно)(?![\\p{L}])", RegexOption.IGNORE_CASE)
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

    private fun protected(sentence: String): Boolean =
        sentence.any { it.isDigit() } || factual.containsMatchIn(sentence) ||
            uncertainty.containsMatchIn(sentence) || dependent.containsMatchIn(sentence) ||
            sentence.contains(':') || sentence.contains(';') ||
            // A proper name, symbol or acronym can identify a distinct fact.
            sentence.split(' ').drop(1).any { it.firstOrNull()?.isUpperCase() == true }

    private fun reduceParagraph(paragraph: String, title: String, lead: Boolean): List<String> {
        val polished = SentencePolisher.polish(paragraph, title, lead)
        val sentences = ArticleDigest.sentences(polished, includeTrailing = true)
        if (sentences.isEmpty()) return listOf(polished).filter { it.isNotBlank() }
        val words = sentences.map(::tokens)
        val keep = mutableSetOf<Int>()
        // Keep distinct claims. A sentence may be dropped only when it is
        // an exact repetition, or long prose contains a highly redundant
        // sentence without quantities, qualifications, causal cues or names.
        for (i in sentences.indices) {
            if (sentences.take(i).any { it.equals(sentences[i], ignoreCase = false) }) continue
            keep += i
        }
        if (sentences.size >= 4 && polished.length > 450) {
            for (i in 1 until sentences.lastIndex) {
                if (i !in keep || protected(sentences[i]) || dependent.containsMatchIn(sentences[i + 1])) continue
                val current = words[i]
                if (current.size < 8) continue
                val redundant = keep.any { j ->
                    j != i && words[j].size >= current.size &&
                        current.intersect(words[j]).size.toFloat() / current.size >= .94f &&
                        current.intersect(words[j]).size.toFloat() / words[j].size >= .78f
                }
                if (redundant) keep.remove(i)
            }
        }
        // Keep a referential/contrast sentence attached to preceding context;
        // reflow into 1–3 sentence paragraphs, not arbitrary character cuts.
        val result = mutableListOf<String>()
        var block = mutableListOf<String>()
        fun flush() {
            if (block.isNotEmpty()) result += block.joinToString(" ")
            block = mutableListOf()
        }
        for (i in keep.sorted()) {
            val sentence = sentences[i]
            val connected = dependent.containsMatchIn(sentence)
            if (block.isNotEmpty() && !connected &&
                (block.size >= 2 || block.sumOf { it.length } + sentence.length > 360)) flush()
            block += sentence
            if (block.size >= 3) flush()
        }
        flush()
        return result
    }

    fun summarize(text: String, articleTitle: String = ""): List<DigestSection> =
        parse(text).mapIndexed { sectionIndex, section ->
            val seenParagraphs = mutableSetOf<String>()
            val paragraphs = section.paragraphs.flatMapIndexed { index, paragraph ->
                if (!seenParagraphs.add(paragraph)) emptyList()
                else reduceParagraph(paragraph, articleTitle, sectionIndex == 0 && index == 0 && section.title == null)
            }
            section.copy(paragraphs = paragraphs)
        }
}
