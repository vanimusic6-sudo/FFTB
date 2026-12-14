package com.github.terrakok.wikwok.data

import kotlin.test.*

class QuestionSearchTest {
    @Test fun mapsNaturalQuestionsToConcepts() {
        assertEquals("Rayleigh scattering", QuestionSearch.queries("Why is the sky blue?", EnglishLanguage).first())
        val russian = Language("Russian", "ru")
        assertEquals("Рэлеевское рассеяние", QuestionSearch.queries("Почему небо голубое?", russian).first())
    }
    @Test fun leavesNormalTitleAlone() {
        assertEquals(listOf("Quantum mechanics"), QuestionSearch.queries("Quantum mechanics", EnglishLanguage))
    }
    @Test fun unrelatedQuestionsStillUseKeywordsAndOriginal() {
        val q = "Why do volcanoes erupt?"
        val variants = QuestionSearch.queries(q, EnglishLanguage)
        assertTrue("volcanoes erupt" in variants)
        assertTrue(q in variants)
    }
}
