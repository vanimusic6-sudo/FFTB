package com.github.terrakok.wikwok.data

internal data class DigestSection(val title: String?, val paragraphs: List<String>)

/** Keep all meaningful sections, but compress the wording and redundant sentences
 * inside every paragraph. No fixed limit for an entire article. */
internal object SectionDigest {
    private val heading = Regex("^={2,6}\\s*(.*?)\\s*={2,6}$")
    private val appendix = Regex("^(references|notes|bibliography|external links|see also|further reading|citations|примечания|литература|ссылки|см\\. также|источники|библиография)$", RegexOption.IGNORE_CASE)
    private val citation = Regex("\\[(?:\\d+(?:\\s*[,–-]\\s*\\d+)*)\\]")
    private val whitespace = Regex("\\s+")
    private val dependent = Regex("^(?:it|they|this|these|those|however|therefore|thus|although|for example|in contrast|он|она|оно|они|это|эти|однако|поэтому|также|например|при этом|в отличие)(?:\\s|[,.:;!?]|$)", RegexOption.IGNORE_CASE)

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

    private fun reduceParagraph(paragraph: String, title: String, lead: Boolean): List<String> {
        val polished = SentencePolisher.polish(paragraph, title, lead)
        val sentences = ArticleDigest.sentences(polished, includeTrailing = true)
        if (sentences.isEmpty()) return listOf(polished).filter { it.isNotBlank() }
        val keep = mutableListOf<Int>()
        val seen = mutableSetOf<String>()
        // Exact repetitions are safe to remove. Similar vocabulary alone is not
        // evidence that two sentences express the same proposition.
        for (i in sentences.indices) {
            if (seen.add(sentences[i])) keep += i
        }
        // Keep a referential/contrast sentence attached to preceding context;
        // reflow into 1–3 sentence paragraphs, not arbitrary character cuts.
        val result = mutableListOf<String>()
        var block = mutableListOf<String>()
        fun flush() {
            if (block.isNotEmpty()) result += block.joinToString(" ")
            block = mutableListOf()
        }
        for (i in keep) {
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
