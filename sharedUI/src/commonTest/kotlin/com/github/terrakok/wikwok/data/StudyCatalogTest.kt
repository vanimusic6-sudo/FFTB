package com.github.terrakok.wikwok.data

import kotlin.test.*

class StudyCatalogTest {
    @Test fun eachSubjectHasContentAndQuestions() {
        StudySubject.entries.forEach { subject ->
            val units = studyCatalog.filter { it.subject == subject }
            assertTrue(units.size >= 2)
            units.forEach { unit ->
                assertTrue(unit.questions.isNotEmpty())
                unit.questions.forEach { q ->
                    assertEquals(4, q.options.distinct().size)
                    assertTrue(q.correct in q.options.indices)
                    assertTrue(q.explanation.isNotBlank())
                }
            }
        }
    }

    @Test fun mistakesGiveHigherPriorityThanMasteredMaterial() {
        assertTrue(studyPriority(1, 4) > studyPriority(4, 4))
        assertTrue(studyPriority(0, 0) > studyPriority(4, 4))
    }
}
