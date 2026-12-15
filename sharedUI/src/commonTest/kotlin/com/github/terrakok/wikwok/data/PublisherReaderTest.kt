package com.github.terrakok.wikwok.data

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertNull

class PublisherReaderTest {
    private val first = "The researchers describe an unusual mechanism that helps explain how a particular process works in the natural world. It was observed under controlled experimental conditions."
    private val second = "A separate experiment measured how the same process changes over time and provided evidence for the proposed explanation. The team compared the results with previous observations."
    private val third = "The findings establish a useful starting point for further research, although more experiments are needed to determine how broadly the mechanism applies in different environments."
    private val fourth = "This detailed explanation connects the underlying physical processes with a practical example and illustrates the importance of independent evidence in understanding the phenomenon."

    @Test fun extractsVisibleArticleAndIgnoresNoise() {
        val html = """<main><article><div class="article-body"><h2>Mechanism</h2>
            <p>$first</p><script>secret script</script><p>$second</p>
            <aside>unrelated promotion</aside><div hidden><p>hidden material</p></div>
            <p>$third</p><p>$fourth</p><div class="related-articles">unrelated links</div>
            </div></article></main>"""
        val result = requireNotNull(extractPublisherText(html, "Title"))
        assertTrue(result.contains("== Mechanism =="))
        assertTrue(result.contains(first))
        assertTrue(result.contains(fourth))
        assertFalse(result.contains("secret script"))
        assertFalse(result.contains("hidden material"))
        assertFalse(result.contains("unrelated"))
    }

    @Test fun rejectsPaywalledAndUnstructuredPages() {
        assertNull(extractPublisherText("""<script>{"isAccessibleForFree":false}</script><article><p>$first</p><p>$second</p><p>$third</p><p>$fourth</p></article>""", "Title"))
        assertNull(extractPublisherText("<body><p>$first</p><p>$second</p><p>$third</p><p>$fourth</p></body>", "Title"))
        assertTrue(isPublisherReaderUrl("https://nplus1.ru/news/example", EducationSource.NPLUS1))
        assertFalse(isPublisherReaderUrl("https://nplus1.ru.evil.test/news", EducationSource.NPLUS1))
        assertFalse(isPublisherReaderUrl("https://nplus1.ru@evil.test/news", EducationSource.NPLUS1))
    }
}
