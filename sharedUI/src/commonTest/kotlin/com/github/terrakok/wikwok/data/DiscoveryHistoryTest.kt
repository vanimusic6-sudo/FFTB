package com.github.terrakok.wikwok.data

import kotlin.test.*

class DiscoveryHistoryTest {
    private fun article(id: Int) = WikipediaArticle(id, "Topic $id", "https://example.org/$id",
        "A substantial description of an interesting scientific phenomenon and its origin. ".repeat(5),
        "https://example.org/image.jpg", pageLength = 15000, editorial = true)
    @Test fun openedHistorySurvivesFurtherImpressions() {
        val a = article(1)
        val history = DiscoveryHistory().record(a, true).record(a, false)
        assertEquals(listOf(a.identity), history.opened)
        assertEquals(1, history.archive.size)
    }
    @Test fun reservePrefersPreviouslyUnopenedAndExcludesQueue() {
        val a = article(1); val b = article(2); val c = article(3)
        val h = DiscoveryHistory().record(a, true).record(b, false).record(c, false)
        assertEquals(listOf(b.identity, a.identity), h.reserve(EnglishLanguage, setOf(c.identity), 3).map { it.identity })
    }
    @Test fun existingCurrentCardDoesNotMove() {
        val a = article(1); val b = article(2); val c = article(3); val d = article(4)
        assertEquals(listOf(a,b,d,c), appendDiscovery(listOf(a,b,c), listOf(d), 0, setOf(a.identity,c.identity)))
    }
}
