package com.github.terrakok.wikwok.data

import com.github.terrakok.wikwok.Log
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

@Serializable
data class WikipediaArticle(
    val id: Int,
    val title: String,
    val url: String,
    val extract: String,
    val thumbnail: String?,
    val language: Language = EnglishLanguage, // preserve old saved articles
    val thumbnailWidth: Int? = null,
    val thumbnailHeight: Int? = null,
    val categories: List<String> = emptyList(),
    val source: EducationSource = EducationSource.WIKIPEDIA,
    val externalId: String? = null,
    val fullText: String? = null,
    val attribution: String? = null,
    val pageLength: Int = 0,
    val editorial: Boolean = false
)

/**
 * Service for fetching Wikipedia articles
 */
class WikipediaService {
    private val client: HttpClient = HttpClient {
        install(HttpTimeout) { requestTimeoutMillis = 9000; connectTimeoutMillis = 5000; socketTimeoutMillis = 7000 }
        defaultRequest { header("Api-User-Agent", "FFTB/0.9.1 (https://github.com/vanimusic6-sudo/FFTB)") }
    }
    // Separate, anonymous reader client. Never forward cookies or follow arbitrary redirects.
    private val readerClient = HttpClient {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 12000; connectTimeoutMillis = 5000; socketTimeoutMillis = 8000 }
        defaultRequest {
            header("User-Agent", "FFTB Reader/1.0 (+https://github.com/vanimusic6-sudo/FFTB)")
            header("Accept", "text/html, application/xhtml+xml")
        }
    }
    private val educationCatalog = EducationCatalog(client)
    private val cacheLock = Mutex()
    private val fullCache = linkedMapOf<String, String>()
    private val talkCache = linkedMapOf<String, DiscussionPage>()

    private suspend fun query(language: Language, params: Map<String, Any>, source: EducationSource = EducationSource.WIKIPEDIA): JsonObject {
        require(popularLanguages.any { it.code == language.code })
        var last: Exception? = null
        repeat(2) { attempt ->
            try {
                val response = client.get(source.host(language) + "/w/api.php") {
                    parameter("format", "json")
                    parameter("formatversion", 2)
                    parameter("origin", "*")
                    params.forEach { (key, value) -> parameter(key, value) }
                }
                if (response.status.value == 429 || response.status.value in 500..599) {
                    val wait = response.headers["Retry-After"]?.toLongOrNull()?.coerceIn(1, 30)
                    if (attempt == 1) error("Wikipedia HTTP ${response.status.value}")
                    delay((wait ?: (1L shl attempt)) * 1000)
                } else {
                    if (!response.status.isSuccess()) throw IllegalArgumentException("Wikipedia HTTP ${response.status.value}")
                    val json = Json.parseToJsonElement(response.bodyAsText()).jsonObject
                    val code = json["error"]?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull
                    if (code == null) return json
                    if (code !in setOf("maxlag", "ratelimited", "readonly")) throw IllegalArgumentException("Wikipedia API: $code")
                    if (attempt == 1) error("Wikipedia API: $code")
                    delay((1L shl attempt) * 1000)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: IllegalArgumentException) { throw e }
            catch (e: Exception) {
                last = e
                if (attempt < 1) delay(650L * (attempt + 1))
            }
        }
        throw last ?: IllegalStateException("Wikipedia unavailable")
    }

    private fun pages(root: JsonObject) = root["query"]?.jsonObject?.get("pages")?.jsonArray.orEmpty()

    suspend fun getImageFallback(article: WikipediaArticle, width: Int = 500): String? {
        if (!article.source.isWiki) return null
        val root = query(article.language, mapOf("action" to "query", "pageids" to article.id,
            "prop" to "pageimages", "piprop" to "thumbnail", "pithumbsize" to width.coerceIn(250, 960), "pilimit" to 1), article.source)
        return pages(root).firstOrNull()?.jsonObject?.get("thumbnail")?.jsonObject?.get("source")?.jsonPrimitive?.contentOrNull
    }

    suspend fun getDiscussion(article: WikipediaArticle): DiscussionPage {
        cacheLock.withLock { talkCache[article.url] }?.let { return it }
        if (!article.source.isWiki) return DiscussionPage(article.url, emptyList())
        val host = article.source.host(article.language)
        val lookup = query(article.language, mapOf("action" to "query", "pageids" to article.id, "prop" to "info", "inprop" to "talkid"), article.source)
        val page = pages(lookup).firstOrNull()?.jsonObject ?: error("Article lookup failed")
        val talkId = page["talkid"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
            ?: return DiscussionPage(article.url, emptyList())
        val parsed = query(article.language, mapOf("action" to "parse", "pageid" to talkId, "prop" to "text",
            "disableeditsection" to 1, "redirects" to 1), article.source)
        val data = parsed["parse"]?.jsonObject ?: error("Talk page missing")
        val html = data["text"]?.jsonPrimitive?.contentOrNull ?: error("Talk page text missing")
        val result = DiscussionPage("$host/wiki?curid=$talkId", withContext(Dispatchers.Default) { parseDiscussionHtml(html) })
        cacheLock.withLock {
            talkCache[article.url] = result
            while (talkCache.size > 24) talkCache.remove(talkCache.keys.first())
        }
        return result
    }

    suspend fun getFullArticle(article: WikipediaArticle): String {
        if (article.source.isRss) {
            // Fetch only when the user opens an article. Keep editorial text in memory,
            // not in the feed cache or a persistent copy of the publisher's site.
            return loadPublisherArticle(article)
        }
        if (!article.source.isWiki) return article.fullText ?: article.extract
        cacheLock.withLock { fullCache[article.url] }?.let { return it }
        val root = query(article.language, mapOf("action" to "query", "prop" to "extracts", "pageids" to article.id,
            "explaintext" to 1, "exsectionformat" to "wiki"), article.source)
        val result = pages(root).firstOrNull()?.jsonObject?.get("extract")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() } ?: error("Article text is unavailable")
        cacheLock.withLock {
            fullCache[article.url] = result
            while (fullCache.size > 20) fullCache.remove(fullCache.keys.first())
        }
        return result
    }

    private suspend fun loadPublisherArticle(article: WikipediaArticle): String {
        var url = article.url
        repeat(4) {
            require(isPublisherReaderUrl(url, article.source)) { "Untrusted article URL" }
            val response = readerClient.get(url)
            if (response.status.value in setOf(301, 302, 303, 307, 308)) {
                val location = response.headers[HttpHeaders.Location] ?: error("Redirect without location")
                val next = if (location.startsWith("/") && !location.startsWith("//"))
                    "https://" + Url(url).host + location else location
                require(isPublisherReaderUrl(next, article.source)) { "Untrusted redirect" }
                url = next
            } else {
                check(response.status.isSuccess()) { "Publisher HTTP " + response.status.value }
                val contentType = response.headers[HttpHeaders.ContentType].orEmpty().lowercase()
                check(contentType.startsWith("text/html") || contentType.startsWith("application/xhtml+xml")) { "Not an HTML article" }
                check((response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: 0L) <= 3_000_000L) { "Article too large" }
                val html = response.bodyAsText()
                return withContext(Dispatchers.Default) {
                    extractPublisherText(html, article.title) ?: error("Publisher text unavailable")
                }
            }
        }
        error("Too many redirects")
    }

    suspend fun getRandomArticles(count: Int, language: Language, source: EducationSource = EducationSource.WIKIPEDIA, turn: Int = 0): List<WikipediaArticle> =
        if (source.isWiki) candidates(language, mapOf("generator" to "random", "grnnamespace" to 0, "grnlimit" to count.coerceIn(1, 20)), source)
        else educationCatalog.fetch(source, turn).take(count)

    suspend fun getRelatedArticles(seed: WikipediaArticle, category: String?): List<WikipediaArticle> {
        val generator = if (category != null) mapOf("generator" to "categorymembers", "gcmtitle" to category,
            "gcmnamespace" to 0, "gcmtype" to "page", "gcmlimit" to 20)
        else mapOf("generator" to "search", "gsrsearch" to ("morelike:" + seed.title), "gsrnamespace" to 0, "gsrlimit" to 20)
        return if (seed.source.isWiki) candidates(seed.language, generator, seed.source) else emptyList()
    }

    suspend fun getEditorialArticles(language: Language, turn: Int, seed: Int = 0): List<WikipediaArticle> {
        val titles = DiscoveryTopics.titles(language, turn, seed)
        if (titles.isEmpty()) return getRandomArticles(20, language).filter { discoveryEligible(it) }
        return candidates(language, mapOf("titles" to titles.joinToString("|"), "redirects" to 1), EducationSource.WIKIPEDIA)
            .map { it.copy(editorial = true) }.filter { discoveryEligible(it, curated = true) }
    }

    suspend fun getTopicArticles(language: Language, turn: Int, seed: Int = 0): List<WikipediaArticle> {
        val theme = DiscoveryTopics.theme(language, turn, seed) ?: return getRandomArticles(20, language)
        return candidates(language, mapOf("generator" to "search", "gsrsearch" to theme,
            "gsrnamespace" to 0, "gsrlimit" to 18, "gsroffset" to DiscoveryTopics.topicOffset(turn, seed)), EducationSource.WIKIPEDIA)
    }

    suspend fun getDiscoveryNeighbors(anchor: WikipediaArticle, offset: Int): List<WikipediaArticle> =
        if (!anchor.source.isWiki) emptyList() else candidates(anchor.language,
            mapOf("generator" to "search", "gsrsearch" to ("morelike:" + anchor.title),
                "gsrnamespace" to 0, "gsrlimit" to 18, "gsroffset" to offset.coerceIn(0, 72)), anchor.source)

    suspend fun searchArticles(text: String, language: Language, offset: Int = 0): ArticleSearchPage {
        val term = text.trim().take(160)
        if (term.length < 2) return ArticleSearchPage(emptyList(), null)
        val variants = QuestionSearch.queries(term, language)
        suspend fun fetch(phrase: String, start: Int): ArticleSearchPage {
            val root = candidateQuery(language, mapOf("generator" to "search", "gsrsearch" to phrase,
                "gsrnamespace" to 0, "gsrlimit" to 15, "gsroffset" to start), EducationSource.WIKIPEDIA, true)
            val items = decodeCandidates(root, language, EducationSource.WIKIPEDIA, true)
            val next = root["continue"]?.jsonObject?.get("gsroffset")?.jsonPrimitive?.intOrNull
            return ArticleSearchPage(items, next?.takeIf { it > start })
        }
        if (variants.size == 1) return fetch(variants.first(), offset)
        if (offset > 0) return fetch(variants.first(), offset)
        return kotlinx.coroutines.supervisorScope {
            val pages = variants.map { phrase -> async {
                try { kotlinx.coroutines.withTimeoutOrNull(12000) { fetch(phrase, 0) } }
                catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            } }.awaitAll()
            if (pages.all { it == null }) error("Search unavailable")
            val items = pages.filterNotNull().flatMap { it.articles }
            ArticleSearchPage(QuestionSearch.rank(term, variants, items).take(30), pages.firstOrNull()?.nextOffset)
        }
    }

    private suspend fun candidates(language: Language, generator: Map<String, Any>, source: EducationSource): List<WikipediaArticle> =
        decodeCandidates(candidateQuery(language, generator, source, false), language, source, false)

    private suspend fun candidateQuery(language: Language, generator: Map<String, Any>, source: EducationSource, search: Boolean): JsonObject =
        query(language, generator + mapOf("action" to "query", "prop" to if (search) "extracts|info|pageimages|pageprops" else "extracts|info|pageimages|categories|pageprops",
            "inprop" to "url", "exintro" to 1, "exlimit" to 20, "exchars" to if (search) 850 else 1600, "explaintext" to 1,
            "piprop" to "thumbnail", "pithumbsize" to if (search) 330 else 960, "pilimit" to 20,
            "ppprop" to "disambiguation") + (if (search) emptyMap() else mapOf("clshow" to "!hidden", "cllimit" to 100)), source)

    private suspend fun decodeCandidates(root: JsonObject, language: Language, source: EducationSource, search: Boolean): List<WikipediaArticle> =
        withContext(Dispatchers.Default) {
            val ordered = pages(root).sortedBy { it.jsonObject["index"]?.jsonPrimitive?.intOrNull ?: Int.MAX_VALUE }
            ordered.mapNotNull { element ->
                val page = element.jsonObject
                if (!search && page["pageprops"]?.jsonObject?.containsKey("disambiguation") == true) return@mapNotNull null
                val id = page["pageid"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: return@mapNotNull null
                val title = page["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val extract = page["extract"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val image = page["thumbnail"]?.jsonObject
                val thumb = image?.get("source")?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
                if (!search && (extract.length < 45 || thumb == null)) return@mapNotNull null
                WikipediaArticle(id, title, page["fullurl"]?.jsonPrimitive?.contentOrNull
                    ?: source.host(language) + "/wiki?curid=$id", extract, thumb, language,
                    image?.get("width")?.jsonPrimitive?.intOrNull, image?.get("height")?.jsonPrimitive?.intOrNull,
                    page["categories"]?.jsonArray.orEmpty().mapNotNull {
                        it.jsonObject["title"]?.jsonPrimitive?.contentOrNull
                    }.filter(::usefulCategory).take(16), source = source,
                    pageLength = page["length"]?.jsonPrimitive?.intOrNull ?: 0)
            }.distinctBy { it.identity }
        }
}
data class ArticleSearchPage(val articles: List<WikipediaArticle>, val nextOffset: Int?)
