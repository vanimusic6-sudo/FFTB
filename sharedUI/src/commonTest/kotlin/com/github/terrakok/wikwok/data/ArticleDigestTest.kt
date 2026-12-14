package com.github.terrakok.wikwok.data

import kotlin.test.*

class ArticleDigestTest {
    @Test fun preservesNumbersAndAbbreviations() {
        val text = "In 1905, Dr. Einstein developed a theory. The measured value was 3.14 units. An incomplete clause"
        val sentences = ArticleDigest.sentences(text)
        assertEquals(listOf("In 1905, Dr. Einstein developed a theory.", "The measured value was 3.14 units."), sentences)
    }
    @Test fun summaryUsesSourceSentencesAndSkipsAppendix() {
        val lead = "Биолюминесценция — способность живых организмов испускать видимый свет."
        val fact = "Биолюминесценция возникает в результате химической реакции с участием особых веществ."
        val reference = "Биолюминесценция рассматривается в статье энциклопедического справочника."
        val result = ArticleDigest.summary("$lead\n$fact\n== Литература ==\n$reference", "Биолюминесценция")
        assertTrue(lead in result)
        assertTrue(fact in result)
        assertFalse(reference in result)
        assertTrue(result.all { it == lead || it == fact })
    }
    @Test fun noLongUnboundedFallback() {
        val text = "unbroken ".repeat(1000)
        assertTrue(ArticleDigest.summary(text, "Unbroken").isEmpty())
        assertTrue(ArticleDigest.preview(text, "Unbroken").length <= 420)
    }
    @Test fun shortExtractDoesNotTreatDependentSentenceAsIndependentFact() {
        val lead = "A pulsar is a rotating neutron star with a very strong magnetic field."
        val dependent = "It can produce beams of radiation because of the intense magnetic field."
        assertEquals(listOf("$lead $dependent"), ArticleDigest.summary("$lead $dependent", "Pulsar"))
    }
}
