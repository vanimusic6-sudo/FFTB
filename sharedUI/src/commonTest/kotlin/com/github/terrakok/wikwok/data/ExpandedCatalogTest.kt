package com.github.terrakok.wikwok.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExpandedCatalogTest {
    @Test fun languagesAndRotation() {
        val ru = popularLanguages.first { it.code == "ru" }
        assertEquals(8, sourcesFor(ru).count { it.isRss })
        assertEquals(6, sourcesFor(EnglishLanguage).count { it.isRss })
        for (language in listOf(ru, EnglishLanguage)) {
            val expected = sourcesFor(language).filter { !it.isWiki }.toSet()
            val actual = (0..3).flatMap { rotatingExternalSources(language, it, 42) }.toSet()
            assertEquals(expected, actual)
            assertTrue(rotatingExternalSources(language, 1, 42).size <= 3)
        }
    }

    @Test fun atomPreviewRespectsLanguageAndDomain() {
        val xml = """<feed><entry><title>How an unusual mechanism works</title>
            <link rel="self" href="https://example.org/entry"/>
            <link rel="alternate" href="https://theconversation.com/example"/>
            <summary type="html">An interesting scientific discovery explains why this surprising phenomenon takes place in the natural world.</summary>
            </entry></feed>"""
        val result = parseScienceRss(xml, EducationSource.CONVERSATION).single()
        assertEquals("en", result.language.code)
        assertEquals("https://theconversation.com/example", result.url)
        assertTrue(discoveryEligible(result))
    }
}
