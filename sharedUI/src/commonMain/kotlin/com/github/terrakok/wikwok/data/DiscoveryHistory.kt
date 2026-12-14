
package com.github.terrakok.wikwok.data

import kotlinx.serialization.Serializable

@Serializable
internal data class DiscoveryHistory(
    val opened: List<String> = emptyList(),
    val archive: List<WikipediaArticle> = emptyList()
) {
    fun record(article: WikipediaArticle, expanded: Boolean): DiscoveryHistory =
        copy(
            opened = if (expanded) (opened.filterNot { it == article.identity } + article.identity).takeLast(3000) else opened,
            archive = (archive.filterNot { it.identity == article.identity } +
                article.copy(fullText = if (article.source.isWiki) null else article.fullText?.take(16000))).takeLast(120)
        )
    // The visible page and any queued items are never moved or duplicated.
    fun reserve(language: Language, excluded: Set<String>, count: Int): List<WikipediaArticle> {
        val expanded = opened.toSet()
        return archive.filter { it.language.code == language.code && it.identity !in excluded && discoveryEligible(it, it.editorial) }
            .sortedBy { if (it.identity in expanded) 1 else 0 }.take(count)
    }
}
