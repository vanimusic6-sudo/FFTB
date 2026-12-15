package com.github.terrakok.wikwok.data

import kotlin.test.*

class DiscoveryQualityTest {
    private val detailed = "A detailed account of the physical processes and scientific observations that explain the phenomenon, with historical context and examples. ".repeat(3)
    private fun article(title: String, text: String = detailed, categories: List<String> = emptyList(), image: String? = "https://example.org/image.jpg", length: Int = 18000) =
        WikipediaArticle(10, title, "https://example.org/wiki/10", text, image, categories = categories, pageLength = length)

    @Test fun rejectsThinAndAdministrativePages() {
        assertFalse(discoveryEligible(article("A stub", "A short description.")))
        assertFalse(discoveryEligible(article("Tintic School District")))
        assertFalse(discoveryEligible(article("Village", "Example is a village in a region. " + detailed)))
        assertFalse(discoveryEligible(article("Ткемкарави", "Ткемкарави — село в Грузии. " + detailed)))
        assertFalse(discoveryEligible(article("Local place", categories = listOf("Category:Villages in Utah"))))
        assertFalse(discoveryEligible(article("List of rivers")))
        assertFalse(discoveryEligible(article("Quantum optics", image = null)))
        assertFalse(discoveryEligible(article("Quantum optics", length = 1000)))
    }
    @Test fun permitsSubstantiveScienceAndCulture() {
        assertTrue(discoveryEligible(article("Quantum entanglement")))
        assertTrue(discoveryEligible(article("Rosetta Stone", categories = listOf("Ancient Egypt"))))
    }
    @Test fun rotatingEditorialTopicsAreNotIdentical() {
        assertNotEquals(DiscoveryTopics.titles(EnglishLanguage, 0), DiscoveryTopics.titles(EnglishLanguage, 1))
        assertEquals(10, DiscoveryTopics.titles(EnglishLanguage, 0).distinct().size)
        assertTrue(DiscoveryTopics.titles(EnglishLanguage, 0).intersect(DiscoveryTopics.titles(EnglishLanguage, 1).toSet()).isEmpty())
    }
    @Test fun installationsUseDifferentDecks() {
        val a = DiscoveryTopics.titles(EnglishLanguage, 0, 17)
        val b = DiscoveryTopics.titles(EnglishLanguage, 0, 91)
        assertNotEquals(a, b)
        assertEquals(a, DiscoveryTopics.titles(EnglishLanguage, 0, 17))
        assertNotEquals((0..7).map { DiscoveryTopics.theme(EnglishLanguage, it, 17) },
            (0..7).map { DiscoveryTopics.theme(EnglishLanguage, it, 91) })
    }
}
