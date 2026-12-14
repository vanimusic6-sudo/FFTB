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
    val attribution: String? = null
)

/**
 * Service for fetching Wikipedia articles
 */
class WikipediaService {
    private val client: HttpClient = HttpClient {
        install(HttpTimeout) { requestTimeoutMillis = 14000; connectTimeoutMillis = 7000; socketTimeoutMillis = 10000 }
        defaultRequest { header("Api-User-Agent", "FFTB/0.5.1 (https://github.com/vanimusic6-sudo/FFTB)") }
    }
    private val educationCatalog = EducationCatalog(client)
    private val cacheLock = Mutex()
    private val fullCache = linkedMapOf<String, String>()
    private val talkCache = linkedMapOf<String, DiscussionPage>()

    private suspend fun query(language: Language, params: Map<String, Any>, source: EducationSource = EducationSource.WIKIPEDIA): JsonObject {
        require(popularLanguages.any { it.code == language.code })
        var last: Exception? = null
        repeat(3) { attempt ->
            try {
                val response = client.get(source.host(language) + "/w/api.php") {
                    parameter("format", "json")
                    parameter("formatversion", 2)
                    parameter("origin", "*")
                    params.forEach { (key, value) -> parameter(key, value) }
                }
                if (response.status.value == 429 || response.status.value in 500..599) {
                    val wait = response.headers["Retry-After"]?.toLongOrNull()?.coerceIn(1, 30)
                    if (attempt == 2) error("Wikipedia HTTP ${response.status.value}")
                    delay((wait ?: (1L shl attempt)) * 1000)
                } else {
                    if (!response.status.isSuccess()) throw IllegalArgumentException("Wikipedia HTTP ${response.status.value}")
                    val json = Json.parseToJsonElement(response.bodyAsText()).jsonObject
                    val code = json["error"]?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull
                    if (code == null) return json
                    if (code !in setOf("maxlag", "ratelimited", "readonly")) throw IllegalArgumentException("Wikipedia API: $code")
                    if (attempt == 2) error("Wikipedia API: $code")
                    delay((1L shl attempt) * 1000)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: IllegalArgumentException) { throw e }
            catch (e: Exception) {
                last = e
                if (attempt < 2) delay(650L * (attempt + 1))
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

    suspend fun getRandomArticles(count: Int, language: Language, source: EducationSource = EducationSource.WIKIPEDIA, turn: Int = 0): List<WikipediaArticle> =
        if (source.isWiki) candidates(language, mapOf("generator" to "random", "grnnamespace" to 0, "grnlimit" to count.coerceIn(1, 20)), source)
        else educationCatalog.fetch(source, turn).take(count)

    suspend fun getRelatedArticles(seed: WikipediaArticle, category: String?): List<WikipediaArticle> {
        val generator = if (category != null) mapOf("generator" to "categorymembers", "gcmtitle" to category,
            "gcmnamespace" to 0, "gcmtype" to "page", "gcmlimit" to 20)
        else mapOf("generator" to "search", "gsrsearch" to ("morelike:" + seed.title), "gsrnamespace" to 0, "gsrlimit" to 20)
        return if (seed.source.isWiki) candidates(seed.language, generator, seed.source) else emptyList()
    }

    private suspend fun candidates(language: Language, generator: Map<String, Any>, source: EducationSource): List<WikipediaArticle> {
        val root = query(language, generator + mapOf("action" to "query", "prop" to "extracts|info|pageimages|categories|pageprops",
            "inprop" to "url", "exintro" to 1, "exlimit" to 20, "exsentences" to 4, "explaintext" to 1,
            "piprop" to "thumbnail", "pithumbsize" to 960, "pilimit" to 20,
            "clshow" to "!hidden", "cllimit" to 200, "ppprop" to "disambiguation"), source)
        return withContext(Dispatchers.Default) {
            pages(root).mapNotNull { element ->
                val page = element.jsonObject
                if (page["pageprops"]?.jsonObject?.containsKey("disambiguation") == true) return@mapNotNull null
                val id = page["pageid"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 } ?: return@mapNotNull null
                val title = page["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val extract = page["extract"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.length >= 45 } ?: return@mapNotNull null
                val image = page["thumbnail"]?.jsonObject ?: return@mapNotNull null
                val thumb = image["source"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
                WikipediaArticle(id, title, page["fullurl"]?.jsonPrimitive?.contentOrNull
                    ?: source.host(language) + "/wiki?curid=$id", extract, thumb, language,
                    image["width"]?.jsonPrimitive?.intOrNull, image["height"]?.jsonPrimitive?.intOrNull,
                    page["categories"]?.jsonArray.orEmpty().mapNotNull {
                        it.jsonObject["title"]?.jsonPrimitive?.contentOrNull
                    }.filter(::usefulCategory).take(16), source = source)
            }.distinctBy { it.identity }
        }
    }
}
