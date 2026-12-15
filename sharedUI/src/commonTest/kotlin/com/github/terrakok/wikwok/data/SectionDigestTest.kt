package com.github.terrakok.wikwok.data

import kotlin.test.*

class SectionDigestTest {
    @Test fun retainsIndependentSectionsAndShortFacts() {
        val sections = SectionDigest.summarize(
            "Lead paragraph.\n== History ==\nThe experiment began in 1920.\n== Mechanism ==\nThe reaction produces light.\n== Applications ==\nSome organisms use light for communication.\n== References ==\nBibliography.\n=== Books ===\nBook details."
        )
        assertEquals(listOf(null, "History", "Mechanism", "Applications"), sections.map { it.title })
        assertEquals("The experiment began in 1920.", sections[1].paragraphs.single())
        assertEquals("The reaction produces light.", sections[2].paragraphs.single())
    }

    @Test fun removesRepeatedSentencesButRetainsDistinctFacts() {
        val repeated = "The phenomenon produces visible light."
        val numerical = "The experiment involved 27 samples."
        val qualified = "However, the results may not apply under all conditions."
        val original = "$repeated $repeated $numerical $qualified"
        val result = SectionDigest.summarize(original).single().paragraphs.joinToString(" ")
        assertEquals("$repeated $numerical $qualified", result)
        assertTrue(result.length < original.length)
    }

    @Test fun shortensSingleDefinitionWithManyAliases() {
        val source = "Полярное сияние, северное сияние (aurora borealis), южное сияние (aurora australis), аврора (aurora), устар. «па́зори», описательно, зорники, сполохи, столбы́— атмосферное оптическое явление, свечение верхних слоёв атмосфер планет, возникающее вследствие взаимодействия магнитосферы планеты с заряженными частицами солнечного ветра."
        val output = SectionDigest.summarize(source, "Полярное сияние").single().paragraphs.joinToString(" ")
        assertTrue(output.length < source.length)
        assertTrue(output.startsWith("Полярное сияние —"))
        assertTrue(output.contains("магнитосферы планеты"))
        assertTrue(output.contains("заряженными частицами солнечного ветра"))
        assertFalse(output.contains("aurora borealis"))
    }

    @Test fun keepsParentheticalFactsAndNumbers() {
        val source = "The temperature was 3.14 K (measured in 2020). It may not apply at higher pressures."
        assertEquals(source, SectionDigest.summarize(source).single().paragraphs.joinToString(" "))
    }

    @Test fun similarWordsDoNotMakeClaimsEquivalent() {
        val first = "Pressure increases temperature in the confined gas."
        val second = "Temperature increases pressure in the confined gas."
        val result = SectionDigest.summarize("$first $second").single().paragraphs.joinToString(" ")
        assertEquals("$first $second", result)
    }

    @Test fun ordinaryEntityListsAreNotAliases() {
        val source = "Углерод, азот, кислород — химические элементы."
        assertEquals(source, SentencePolisher.polish(source, "Углерод", true))
    }

    @Test fun noSentenceCutForUnpunctuatedData() {
        val source = "Height 100 m"
        assertEquals(source, SectionDigest.summarize(source).single().paragraphs.single())
    }
}
