package com.github.terrakok.wikwok.data

/**
 * Short feed preview and legacy compact extract. Expanded reading uses SectionDigest. Every selected sentence comes from the source.
 * No generated facts or numeric edits. Selected passages are not a substitute for context.
 */
internal object ArticleDigest {
    private val abbreviations = setOf("г.", "гг.", "в.", "вв.", "им.", "рис.", "см.", "др.", "т.", "д.", "п.", "н.", "э.",
        "e.g.", "i.e.", "etc.", "mr.", "mrs.", "ms.", "dr.", "prof.", "fig.", "vs.", "st.", "no.", "approx.", "устар.", "описат.", "разг.", "лат.", "англ.", "греч.", "напр.", "ок.", "сокр.", "т.е.", "т.д.", "т.п.")
    private val dependentStart = Regex("^(он|она|оно|они|это|этот|эта|эти|такие|такой|таким образом|однако|поэтому|кроме того|например|также|его|её|их|it|he|she|they|this|these|those|such|however|therefore|thus|for example|in addition|also|its|their)(?:\\s|[,.:;!?]|$)", RegexOption.IGNORE_CASE)
    private val mechanism = Regex("(позволя|благодаря|вследствие|приводит|обусловлен|возникает|работает|способен|способна|используется|отличается|состоит|превраща|вызыва|связано|открыт|обнаружен|уникальн|необычн|because|enables|allows|causes|results in|due to|works|consists of|discovered|produces|unique|unusual|can reach|capable of|used to)", RegexOption.IGNORE_CASE)
    private val heading = Regex("^={2,6}\\s*(.*?)\\s*={2,6}$")
    private val appendix = Regex("^(references|notes|bibliography|external links|see also|further reading|примечания|литература|ссылки|см\\. также|источники)$", RegexOption.IGNORE_CASE)
    private val citation = Regex("\\[(?:\\d+(?:\\s*[,–-]\\s*\\d+)*)\\]")
    private val contextSensitive = Regex("(not|never|only|unless|however|although|may|might|не |лишь|только|однако|хотя|возможно|предполага|вероятно)", RegexOption.IGNORE_CASE)
    private val whitespace = Regex("\\s+")
    private data class Candidate(val text: String, val order: Int, val paragraph: Int)

    // Do not split decimals, initials, common abbreviations or incomplete API excerpts.
    internal fun sentences(text: String, includeTrailing: Boolean = false): List<String> {
        val cleaned = whitespace.replace(citation.replace(text, ""), " ").trim()
        val out = mutableListOf<String>()
        var start = 0
        var i = 0
        var depth = 0
        while (i < cleaned.length) {
            val ch = cleaned[i]
            if (ch == '(' || ch == '[') depth++
            if (ch == ')' || ch == ']') depth = (depth - 1).coerceAtLeast(0)
            if (depth == 0 && (ch == '.' || ch == '!' || ch == '?')) {
                var end = i + 1
                while (end < cleaned.length && cleaned[end] in "\"»”’')]}") end++
                if (end == cleaned.length || cleaned[end].isWhitespace()) {
                    val token = cleaned.substring(start, i + 1).substringAfterLast(' ').lowercase()
                    val initial = token.length == 2 && token[0].isLetter()
                    val ellipsis = ch == '.' && (i > 0 && cleaned[i - 1] == '.')
                    val next = cleaned.getOrNull(end + 1)
                    if (!initial && token !in abbreviations && !ellipsis && (next == null || !next.isLowerCase())) {
                        val sentence = cleaned.substring(start, end).trim()
                        if (sentence.isNotBlank()) out += sentence
                        start = end
                        i = end - 1
                    }
                }
            }
            i++
        }
        if (includeTrailing && start < cleaned.length) cleaned.substring(start).trim().takeIf { it.isNotEmpty() }?.let { out += it }
        return out
    }

    private fun candidates(text: String): List<Candidate> {
        val out = mutableListOf<Candidate>()
        var skip = false
        var paragraph = 0
        text.take(120000).lineSequence().forEach { raw ->
            val line = raw.trim()
            val section = heading.matchEntire(line)?.groupValues?.get(1)
            if (section != null) {
                skip = appendix.containsMatchIn(section)
            } else if (!skip && line.isNotEmpty()) {
                sentences(line).forEach { s -> out += Candidate(s, out.size, paragraph) }
                paragraph++
            }
        }
        return out
    }
    private fun meaningful(s: String) = s.length in 32..420 && !dependentStart.containsMatchIn(s) &&
        s.count { it.isLetter() } >= s.length * .55f &&
        s.count { it == '(' || it == '[' } <= 2

    private fun words(s: String) = s.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }
        .joinToString("").split(' ').filter { it.length >= 4 }.toSet()
    private fun overlap(a: String, b: String): Float {
        val aw = words(a); val bw = words(b)
        return aw.intersect(bw).size.toFloat() / minOf(aw.size, bw.size).coerceAtLeast(1)
    }
    private fun score(c: Candidate, title: String): Float {
        val titleWords = words(title)
        val matches = words(c.text).intersect(titleWords).size.coerceAtMost(3)
        val lengthPenalty = ((c.text.length - 150).coerceAtLeast(0) / 110f) + c.text.count { it == '(' || it == ';' } * .35f
        return mechanism.findAll(c.text).take(3).count() * 1.8f + matches * .75f +
            (if (c.text.any { it.isDigit() }) .35f else 0f) - lengthPenalty
    }

    fun preview(text: String, title: String, budget: Int = 240): String {
        val polished = SentencePolisher.polish(text, title, lead = true)
        val all = candidates(polished).filter { meaningful(it.text) }
        val short = all.filter { it.text.length <= budget }
        val first = short.firstOrNull { it.order <= 2 } ?: short.firstOrNull() ?: return sentences(polished.take(4000)).firstOrNull { it.length <= budget && !dependentStart.containsMatchIn(it) }.orEmpty()
        val next = short.drop(1).filter { it.paragraph == first.paragraph &&
            it.order == first.order + 1 && first.text.length + it.text.length + 1 <= budget }
            .maxByOrNull { score(it, title) }
        return listOfNotNull(first.text, next?.text).joinToString(" ")
    }

    fun summary(text: String, title: String, budget: Int = 820): List<String> {
        val source = candidates(text)
        val all = source.filter { meaningful(it.text) && it.text.length <= budget }
        if (all.isEmpty()) return candidates(text).filter { it.text.length <= budget && !dependentStart.containsMatchIn(it.text) }.take(1).map { it.text }
        val picked = mutableListOf<Candidate>()
        val first = all.first()
        picked += first
        var used = first.text.length
        // Pick self-contained facts, keep their original order, avoid repetition.
        val ranked = all.drop(1).sortedByDescending { score(it, title) }
        for (c in ranked) {
            if (picked.size >= 4) break
            if (used + c.text.length + 2 > budget || picked.any { overlap(it.text, c.text) >= .64f }) continue
            if (c.paragraph != first.paragraph && c.order > 1 && (words(c.text).intersect(words(title)).isEmpty() || !mechanism.containsMatchIn(c.text))) continue
            // A claim containing qualifications is kept only near its original context.
            if (contextSensitive.containsMatchIn(c.text) && picked.none { it.paragraph == c.paragraph && kotlin.math.abs(it.order - c.order) <= 1 }) continue
            picked += c
            used += c.text.length + 2
        }
        val ordered = picked.sortedBy { it.order }
        val retained = ordered.map { it.order }.toSet()
        return ordered.map { point ->
            val continuation = source.firstOrNull { it.order == point.order + 1 && it.paragraph == point.paragraph }
            if (continuation != null && continuation.order !in retained && dependentStart.containsMatchIn(continuation.text) &&
                mechanism.containsMatchIn(continuation.text) && continuation.text.length <= 180 &&
                used + continuation.text.length + 1 <= budget && point.text.length + continuation.text.length <= 380) {
                used += continuation.text.length + 1
                point.text + " " + continuation.text
            } else point.text
        }
    }
}
