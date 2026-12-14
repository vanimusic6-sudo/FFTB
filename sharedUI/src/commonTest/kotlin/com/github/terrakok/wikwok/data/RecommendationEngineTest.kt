package com.github.terrakok.wikwok.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecommendationEngineTest {
    @Test fun maintenanceCategoriesAreExcluded() {
        assertFalse(usefulCategory("Category:Articles with short description"))
        assertFalse(usefulCategory("Категория:Статьи с ошибками"))
        assertTrue(usefulCategory("Category:Astrophysics"))
        assertTrue(usefulCategory("Категория:Астрономия"))
    }

    @Test fun identityUsesLanguageAndPageId() {
        val article = WikipediaArticle(42, "Test", "https://en.wikipedia.org/wiki/Test", "A test article.", null)
        assertEquals("en:42", article.identity)
        assertEquals("en:43", article.copy(id = 43).identity)
    }
}
