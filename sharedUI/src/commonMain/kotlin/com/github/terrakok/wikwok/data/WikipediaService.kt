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

@Serializable
data class WikipediaArticle(
    val id: Int,
    val title: String,
    val url: String,
    val extract: String,
    val thumbnail: String?,
    val language: Language = EnglishLanguage, // preserve old saved articles
    val thumbnailWidth: Int? = null,
    val thumbnailHeight: Int? = null
)

/**
 * Service for fetching Wikipedia articles
 */
class WikipediaService {
    private val client: HttpClient = HttpClient { install(HttpTimeout) { requestTimeoutMillis = 25000; connectTimeoutMillis = 12000 } }

    /** Resolve the article's talk ID, then fetch its rendered content. */
    suspend fun getDiscussion(article: WikipediaArticle): DiscussionPage {
        require(popularLanguages.any { it.code == article.language.code })
        val host = "https://${article.language.code}.wikipedia.org"
        val api = "$host/w/api.php"
        val fallback = "$host/wiki/" + ("Talk:" + article.title.replace(' ', '_')).encodeURLParameter()
        val lookup = client.get(api) {
            parameter("action", "query")
            parameter("format", "json")
            parameter("formatversion", 2)
            parameter("pageids", article.id)
            parameter("prop", "info")
            parameter("inprop", "talkid")
            parameter("origin", "*")
        }.body<String>()
        val response = Json.parseToJsonElement(lookup).jsonObject
        if (response["error"] != null) error("Talk page lookup failed")
        val page = response["query"]?.jsonObject?.get("pages")?.jsonArray?.firstOrNull()?.jsonObject
            ?: error("Article lookup failed")
        val talkId = page["talkid"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
            ?: return DiscussionPage(fallback, emptyList())
        val parsed = client.get(api) {
            parameter("action", "parse")
            parameter("format", "json")
            parameter("formatversion", 2)
            parameter("pageid", talkId)
            parameter("prop", "text")
            parameter("disableeditsection", 1)
            parameter("redirects", 1)
            parameter("origin", "*")
        }.body<String>()
        val root = Json.parseToJsonElement(parsed).jsonObject
        if (root["error"] != null) error("Talk page fetch failed")
        val data = root["parse"]?.jsonObject ?: error("Talk page missing")
        val html = data["text"]?.jsonPrimitive?.contentOrNull ?: error("Talk page text missing")
        val title = data["title"]?.jsonPrimitive?.contentOrNull ?: "Talk:" + article.title
        val url = "$host/wiki/" + title.replace(' ', '_').encodeURLParameter()
        return DiscussionPage(url, withContext(Dispatchers.Default) { parseDiscussionHtml(html) })
    }

    /** Fetch the entire plain-text extract, not the five-sentence feed preview. */
    suspend fun getFullArticle(article: WikipediaArticle): String {
        require(popularLanguages.any { it.code == article.language.code })
        val response = client.get("https://${article.language.code}.wikipedia.org/w/api.php") {
            parameter("action", "query")
            parameter("format", "json")
            parameter("prop", "extracts")
            parameter("pageids", article.id)
            parameter("explaintext", 1)
            parameter("exsectionformat", "wiki")
            parameter("origin", "*")
        }.body<String>()
        val page = Json.parseToJsonElement(response).jsonObject["query"]?.jsonObject
            ?.get("pages")?.jsonObject?.get(article.id.toString())?.jsonObject
        return page?.get("extract")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: error("Article text is unavailable")
    }

    /**
     * Fetches a batch of random Wikipedia articles
     * @param count Number of articles to fetch
     * @param languageCode Language code for the Wikipedia API (e.g., "en" for English)
     * @return List of Wikipedia articles
     */
    suspend fun getRandomArticles(count: Int, language: Language): List<WikipediaArticle> {
        try {
            val responseText = client.get("https://${language.code}.wikipedia.org/w/api.php?" +
                    "action=query" +
                    "&format=json" +
                    "&generator=random" +
                    "&grnnamespace=0" +
                    "&prop=extracts|info|pageimages" +
                    "&inprop=url|varianttitles" +
                    "&grnlimit=${count}" +
                    "&exintro=1" +
                    "&exlimit=max" +
                    "&exsentences=5" +
                    "&explaintext=1" +
                    "&piprop=thumbnail" +
                    "&pithumbsize=800" +
                    "&origin=*" +
                    "&variant=${language.code}"
            ).body<String>()
            val jsonElement = Json.parseToJsonElement(responseText)

            // Parse the JSON response manually
            val articles = mutableListOf<WikipediaArticle>()

            val query = jsonElement.jsonObject["query"]?.jsonObject
            val pages = query?.get("pages")?.jsonObject

            pages?.forEach { (_, pageElement) ->
                val page = pageElement.jsonObject
                val id = page["pageid"]?.jsonPrimitive?.int ?: 0
                val title = page["title"]?.jsonPrimitive?.content ?: "Unknown"
                val extract = page["extract"]?.jsonPrimitive?.content ?: ""
                val url = page["fullurl"]?.jsonPrimitive?.content ?: "https://en.wikipedia.org/wiki?curid=$id"

                val image = page["thumbnail"]?.jsonObject
                val thumbnail = image?.get("source")?.jsonPrimitive?.content

                articles.add(
                    WikipediaArticle(
                        id = id,
                        title = title,
                        url = url,
                        extract = extract,
                        thumbnail = thumbnail,
                        language = language,
                        thumbnailWidth = image?.get("width")?.jsonPrimitive?.intOrNull,
                        thumbnailHeight = image?.get("height")?.jsonPrimitive?.intOrNull
                    )
                )
            }

            return articles.filter { it.thumbnail != null && it.extract.length > 15 }
        } catch (e: Exception) {
            // Log the error in a real app
            Log.e(e) { "Error fetching Wikipedia articles" }
            throw e
        }
    }
}
