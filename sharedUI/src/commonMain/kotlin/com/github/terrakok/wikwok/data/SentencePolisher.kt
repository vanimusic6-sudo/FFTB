package com.github.terrakok.wikwok.data

/**
 * Conservative, local sentence editing. Unlike summarization, these rules edit
 * wording inside a selected sentence. Never delete arbitrary parentheses,
 * quantities, conditions, negation or citations carrying factual content.
 */
internal object SentencePolisher {
    private val space = Regex("\\s+")
    private val aliases = Regex("\\s*[—–]\\s+")
    private val protectedAlias = Regex("(\\d|\\bnot\\b|\\bonly\\b|\\bexcept\\b|\\bне\\s|\\bлишь\\b|\\bтолько\\b|\\bкроме\\b|\\bесли\\b)", RegexOption.IGNORE_CASE)
    private val introductoryAlias = Regex("^(?:также|или|устар\\.|описательно|разг\\.|лат\\.|англ\\.)\\s*", RegexOption.IGNORE_CASE)
    private val aliasCharacters = Regex("^[\\p{L}\\p{M}\\s.,«»\"'()\\-–]+$")

    // A glossary definition often starts with six aliases before the actual
    // explanation. Keep the article's exact name; only remove a recognized list.
    private fun trimAliasList(text: String, title: String): String {
        val plainTitle = title.substringBefore(" (").trim()
        if (plainTitle.length < 3) return text
        val dash = aliases.find(text) ?: return text
        val prefix = text.substring(0, dash.range.first).trim()
        if (prefix.length > 320 || protectedAlias.containsMatchIn(prefix)) return text
        val first = prefix.substringBefore(',').trim()
        if (!first.equals(plainTitle, true)) return text
        // Reject prose, names of years and definitions mistaken for aliases.
        val rest = prefix.substringAfter(',', "")
        if (rest.isBlank() || rest.count { it == ',' } < 1) return text
        if (!rest.contains('(') && !Regex("(?:устар\\.|также|иначе|разг\\.|описательно|лат\\.|англ\\.)", RegexOption.IGNORE_CASE).containsMatchIn(rest)) return text
        val names = rest.split(',').filterNot { it.trim().equals("описательно", true) }.map { introductoryAlias.replace(it.trim(), "") }
        if (names.any { it.isBlank() || !aliasCharacters.matches(it) || it.length > 65 ||
            it.substringBefore('(').trim().split(' ').count { w -> w.isNotBlank() } > 5 }) return text
        val predicate = text.substring(dash.range.last + 1).trimStart()
        if (predicate.isBlank()) return text
        return "$first — $predicate"
    }

    private val phrases = listOf(
        "вследствие взаимодействия" to "из-за взаимодействия",
        "вследствие того, что" to "из-за того, что",
        "в связи с тем, что" to "поскольку",
        "посредством" to "с помощью",
        "путём использования" to "с помощью",
        "путем использования" to "с помощью",
        "due to the fact that" to "because",
        "in order to" to "to",
        "by means of" to "using",
        "at the present time" to "currently"
    )

    fun polish(raw: String, title: String = "", lead: Boolean = false): String {
        var text = space.replace(raw, " ").trim()
        if (lead) text = trimAliasList(text, title)
        for ((from, to) in phrases) {
            // Word boundaries are expressed in Unicode rather than ASCII \b.
            val rule = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(from) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
            text = rule.replace(text) { m ->
                if (m.value.first().isUpperCase()) to.replaceFirstChar { it.uppercase() } else to
            }
        }
        // Only split a definition with a clear neuter subject. Do not apply
        // arbitrary participle transformations to names or technical claims.
        if (lead) {
            val definition = Regex("^(.*? — (?:[^.!?]{0,100}?)(?<![\\p{L}])(?:явление|свечение)[^.!?]*?), возникающее (из-за|в результате|при) (.+)$", RegexOption.IGNORE_CASE)
            val match = definition.matchEntire(text)
            if (match != null && !match.groupValues[1].contains(';')) {
                text = match.groupValues[1] + ". Оно возникает " + match.groupValues[2] + " " + match.groupValues[3]
            }
        }
        return text
    }
}
