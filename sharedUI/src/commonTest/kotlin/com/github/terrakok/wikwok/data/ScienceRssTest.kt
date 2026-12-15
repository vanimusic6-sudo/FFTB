package com.github.terrakok.wikwok.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScienceRssTest {
    @Test fun publisherPreviewWithoutImageIsEligible() {
        val xml = """<rss><channel><item>
            <title>Почему светятся глубоководные животные</title>
            <link>https://nplus1.ru/news/example</link>
            <description><![CDATA[<p>Исследователи обнаружили необычный механизм свечения глубоководных организмов, который помогает им общаться.</p>]]></description>
            </item></channel></rss>"""
        val result = parseScienceRss(xml, EducationSource.NPLUS1).single()
        assertEquals("ru", result.language.code)
        assertTrue(discoveryEligible(result))
        assertEquals(result.extract, result.fullText)
        assertEquals(null, result.thumbnail)
        assertTrue(EducationSource.NPLUS1 in sourcesFor(result.language))
        assertTrue(EducationSource.NPLUS1 !in sourcesFor(EnglishLanguage))
    }

    @Test fun rejectsUntrustedLinksAndDtd() {
        val xml = """<rss><channel><item>
            <title>Достаточно длинный заголовок статьи</title>
            <link>https://nplus1.ru.evil.example/story</link>
            <description>Достаточно длинное описание научной статьи, которое не должно быть принято из поддельного домена.</description>
            </item></channel></rss>"""
        assertTrue(parseScienceRss(xml, EducationSource.NPLUS1).isEmpty())
        assertTrue(parseScienceRss("<!DOCTYPE rss>" + xml, EducationSource.NPLUS1).isEmpty())
    }
}
