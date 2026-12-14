package com.github.terrakok.wikwok.data

import kotlin.test.*

class DiverseFeedTest {
    private fun article(id: Int, category: String, source: EducationSource = EducationSource.WIKIPEDIA) =
        WikipediaArticle(id, "$category $id", "https://example.org/$id",
            "A detailed educational item about $category and its properties.", null,
            categories = listOf(category), source = source)

    @Test fun oneArticleCannotBecomeASeed() {
        val a = article(1, "astronomy")
        assertTrue(supportedSeeds(listOf(a)).isEmpty())
        assertTrue(supportedSeeds(listOf(a, a)).isEmpty())
        assertEquals(2, supportedSeeds(listOf(a, article(2, "astronomy"))).size)
    }

    @Test fun capsSimilarResultsAndAvoidsTopicRuns() {
        val personal = (1..15).map { article(it, "astronomy") }
        val topics = listOf("biology", "software", "archaeology", "painting", "physics", "economics", "geography")
        val discovery = (20..40).map { article(it, topics[it % topics.size]) }
        val result = diverseBatch(discovery, personal, emptyList())
        assertTrue(result.size >= 6)
        assertTrue(result.count { it.identity in personal.map { a -> a.identity } } <= 2)
        result.forEachIndexed { index, a ->
            assertFalse(result.take(index).takeLast(3).any { relatedTopics(it, a) })
        }
    }

    @Test fun avoidsThirdSameProviderWhenAlternativeExists() {
        val old = listOf(article(1, "astronomy"), article(2, "biology"))
        val other = article(4, "painting", EducationSource.ARTIC)
        val result = diverseBatch(listOf(article(3, "software"), other), emptyList(), old)
        assertEquals(other.identity, result.first().identity)
    }

    @Test fun sparsePoolStillProducesDiscoveryWithoutPersonalizationFlood() {
        val previous = listOf(article(1, "astronomy"), article(2, "astronomy"), article(3, "astronomy"))
        val candidates = (10..17).map { article(it, "astronomy") }
        val personalized = (30..40).map { article(it, "astronomy") }
        val result = diverseBatch(candidates, personalized, previous)
        assertEquals(candidates.map { it.identity }.toSet(), result.map { it.identity }.toSet())
    }

    @Test fun idsAreSourceSpecific() {
        assertNotEquals(article(42, "painting").identity, article(42, "painting", EducationSource.ARTIC).identity)
    }

    @Test fun onlyEnglishFeedIncludesEnglishOnlyCatalogs() {
        val russian = Language("Russian", "ru")
        assertFalse(EducationSource.NASA in sourcesFor(russian))
        assertTrue(EducationSource.WIKIBOOKS in sourcesFor(russian))
        assertTrue(EducationSource.NASA in sourcesFor(EnglishLanguage))
    }
}
