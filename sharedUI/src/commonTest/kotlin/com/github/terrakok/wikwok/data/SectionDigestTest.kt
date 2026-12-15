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

    @Test fun keepsNumericAndQualifiedParagraphsAndCoverage() {
        val facts = listOf(
            "Definition of the physical phenomenon. ".repeat(15),
            "The experiment involved 27 samples. ".repeat(14),
            "However, the results may not apply under all conditions. ".repeat(12),
            "A description of the observational setting. ".repeat(15),
            "The research team recorded several distinct patterns. ".repeat(14),
            "The structure has a complex arrangement of components. ".repeat(12)
        ).map { it.trim() }
        val selected = SectionDigest.summarize(facts.joinToString("\n")).single().paragraphs
        assertTrue(facts[1] in selected)
        assertTrue(facts[2] in selected)
        assertTrue(selected.sumOf { it.length } >= facts.sumOf { it.length } * .65)
        assertTrue(selected.all { it in facts })
        assertEquals(selected, facts.filter { it in selected })
    }
}
