package com.github.terrakok.wikwok.data

import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
enum class EducationSource(val label: String, val wikiDomain: String? = null) {
    WIKIPEDIA("Wikipedia", "wikipedia"),
    WIKIBOOKS("Wikibooks", "wikibooks"),
    WIKIVOYAGE("Wikivoyage", "wikivoyage"),
    NASA("NASA"),
    ARTIC("Art Institute of Chicago"),
    NPLUS1("N + 1"),
    ELEMENTY("Элементы"),
    HABR_POPSCI("Хабр · Научпоп");
    val isRss: Boolean get() = this in setOf(NPLUS1, ELEMENTY, HABR_POPSCI)
    val isWiki: Boolean get() = wikiDomain != null
    fun labelFor(language: Language): String = if (language.code == "ru") when (this) {
        WIKIPEDIA -> "Википедия"
        WIKIBOOKS -> "Викиучебник"
        WIKIVOYAGE -> "Викигид"
        else -> label
    } else label
}
internal fun EducationSource.host(language: Language): String =
    "https://${language.code}.${requireNotNull(wikiDomain)}.org"

internal fun sourcesFor(language: Language): List<EducationSource> = when (language.code) {
    "en" -> EducationSource.entries.filterNot { it.isRss }
    "ru" -> listOf(EducationSource.WIKIPEDIA, EducationSource.WIKIBOOKS, EducationSource.WIKIVOYAGE,
        EducationSource.NPLUS1, EducationSource.ELEMENTY, EducationSource.HABR_POPSCI)
    "de", "fr", "it", "es", "pt", "nl", "pl", "zh", "uk", "sv", "fa", "he" ->
        listOf(EducationSource.WIKIPEDIA, EducationSource.WIKIBOOKS, EducationSource.WIKIVOYAGE)
    else -> listOf(EducationSource.WIKIPEDIA)
}
private fun JsonObject.string(name: String): String? =
    (get(name) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
private fun JsonObject.array(name: String): List<JsonElement> = (get(name) as? JsonArray).orEmpty()
private fun JsonElement.obj(): JsonObject? = this as? JsonObject
private fun plain(value: String): String = parseDiscussionHtml(value).joinToString("\n\n") { it.text }.trim()

internal class EducationCatalog(private val client: HttpClient) {
    private val nasaTopics = listOf("nebula", "Mars geology", "Earth observation", "space telescope", "lunar geology", "solar physics", "galaxy", "planetary science", "ocean", "satellite")
    private val artTopics = listOf("landscape", "ancient Egypt", "Japanese print", "architecture", "impressionism", "ceramics", "sculpture", "textile", "Renaissance", "botanical illustration")
    suspend fun fetch(source: EducationSource, turn: Int): List<WikipediaArticle> = when (source) {
        EducationSource.NASA -> nasa(turn)
        EducationSource.ARTIC -> art(turn)
        EducationSource.NPLUS1, EducationSource.ELEMENTY, EducationSource.HABR_POPSCI -> rss(source, turn)
        else -> emptyList()
    }
    private suspend fun rss(source: EducationSource, turn: Int): List<WikipediaArticle> {
        val endpoint = when (source) {
            EducationSource.NPLUS1 -> "https://nplus1.ru/rss"
            EducationSource.ELEMENTY -> "https://elementy.ru/rss/news"
            EducationSource.HABR_POPSCI -> "https://habr.com/ru/rss/flows/popsci/articles/?fl=ru"
            else -> return emptyList()
        }
        val response = client.get(endpoint)
        check(response.status.isSuccess())
        val raw = response.bodyAsText()
        return withContext(Dispatchers.Default) {
            val items = parseScienceRss(raw, source)
            if (items.isEmpty()) items else {
                val offset = (turn % items.size)
                (items.drop(offset) + items.take(offset)).take(20)
            }
        }
    }
    private suspend fun nasa(turn: Int): List<WikipediaArticle> {
        val topic = nasaTopics[turn % nasaTopics.size]
        val response = client.get("https://images-api.nasa.gov/search") {
            parameter("q", topic); parameter("media_type", "image")
            parameter("page", 1 + (turn / nasaTopics.size) % 4); parameter("page_size", 20)
        }
        check(response.status.isSuccess())
        val raw = response.bodyAsText()
        return withContext(Dispatchers.Default) {
            Json.parseToJsonElement(raw).jsonObject["collection"]?.obj()?.array("items").orEmpty().mapNotNull { item ->
                val row = item.obj() ?: return@mapNotNull null
                val meta = row.array("data").firstOrNull()?.obj() ?: return@mapNotNull null
                val id = meta.string("nasa_id") ?: return@mapNotNull null
                val title = meta.string("title") ?: return@mapNotNull null
                val description = plain(meta.string("description") ?: return@mapNotNull null)
                if (description.length < 100 || listOf("copyright", "all rights reserved", "used by permission").any { description.contains(it, true) }) return@mapNotNull null
                val image = row.array("links").mapNotNull { it.obj() }.firstOrNull { it.string("rel") == "preview" }?.string("href")
                    ?.replaceFirst("http://", "https://")?.takeIf { it.startsWith("https://images-assets.nasa.gov/") } ?: return@mapNotNull null
                val keywords = meta.array("keywords").mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.take(12)
                WikipediaArticle(id.hashCode(), title, "https://images.nasa.gov/details/" + id.encodeURLParameter(), description.take(1100), image, EnglishLanguage,
                    categories = keywords + listOf("space science", topic), source = EducationSource.NASA, externalId = id,
                    fullText = description, attribution = listOfNotNull("NASA", meta.string("center"), meta.string("photographer"), "NASA media usage guidelines").distinct().joinToString(" · "))
            }
        }
    }
    private suspend fun art(turn: Int): List<WikipediaArticle> {
        val topic = artTopics[turn % artTopics.size]
        val response = client.get("https://api.artic.edu/api/v1/artworks/search") {
            parameter("q", topic); parameter("query[term][is_public_domain]", "true")
            parameter("limit", 20); parameter("page", 1 + (turn / artTopics.size) % 3)
            parameter("fields", "id,title,artist_display,date_display,place_of_origin,medium_display,description,image_id,is_public_domain,classification_titles,credit_line")
        }
        check(response.status.isSuccess())
        val raw = response.bodyAsText()
        return withContext(Dispatchers.Default) {
            Json.parseToJsonElement(raw).jsonObject.array("data").mapNotNull { row ->
                val obj = row.obj() ?: return@mapNotNull null
                if ((obj["is_public_domain"] as? JsonPrimitive)?.booleanOrNull != true) return@mapNotNull null
                val id = (obj["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
                val imageId = obj.string("image_id")?.takeIf { it.all { c -> c.isLetterOrDigit() || c == '-' } } ?: return@mapNotNull null
                val title = obj.string("title") ?: return@mapNotNull null
                val details = listOfNotNull(obj.string("artist_display"), obj.string("date_display"), obj.string("place_of_origin"), obj.string("medium_display")).joinToString("\n")
                val text = listOf(details, plain(obj.string("description").orEmpty())).filter { it.isNotBlank() }.joinToString("\n\n")
                if (text.length < 60) return@mapNotNull null
                val categories = obj.array("classification_titles").mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.take(10)
                WikipediaArticle(id, title, "https://www.artic.edu/artworks/$id", text.take(1100), "https://www.artic.edu/iiif/2/$imageId/full/843,/0/default.jpg", EnglishLanguage,
                    categories = categories + listOf("art history", topic), source = EducationSource.ARTIC, externalId = id.toString(),
                    fullText = text, attribution = listOfNotNull("Art Institute of Chicago", obj.string("credit_line"), "Image: public domain / CC0; description: CC BY 4.0").joinToString(" · "))
            }
        }
    }
}


/** RSS is an editorial preview, not a licence to scrape the original article.
 * Use only the publisher's provided title, excerpt and explicit media thumbnail.
 * No DTD, external entities, scripts or HTML rendering are supported. */
internal fun parseScienceRss(xml: String, source: EducationSource): List<WikipediaArticle> {
    if (!source.isRss || xml.length > 2_000_000 || xml.contains("<!DOCTYPE", true)) return emptyList()
    val host = when (source) {
        EducationSource.NPLUS1 -> "nplus1.ru"
        EducationSource.ELEMENTY -> "elementy.ru"
        EducationSource.HABR_POPSCI -> "habr.com"
        else -> return emptyList()
    }
    val ru = popularLanguages.first { it.code == "ru" }
    fun field(item: String, name: String): String? =
        Regex("<$name(?:\\s[^>]*)?>([\\s\\S]*?)</$name\\s*>", RegexOption.IGNORE_CASE)
            .find(item)?.groupValues?.get(1)?.trim()?.removePrefix("<![CDATA[")?.removeSuffix("]]>")
    fun attr(tag: String, name: String): String? =
        Regex("\\b$name\\s*=\\s*([\"'])(.*?)\\1", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(2)
    fun clean(s: String): String = plain(s).replace(Regex("\\s+"), " ").trim()
    fun https(raw: String?): String? = raw?.trim()?.replace("&amp;", "&")?.replaceFirst("http://", "https://")
        ?.takeIf { it.startsWith("https://") && it.length <= 1800 && it.none { c -> c.isWhitespace() || c == '\\' } }
    fun trustedArticle(url: String): Boolean {
        val authority = url.substringAfter("https://").substringBefore('/').substringBefore('?')
        return authority == host || authority == "www.$host"
    }
    return Regex("<item(?:\\s[^>]*)?>([\\s\\S]*?)</item\\s*>", RegexOption.IGNORE_CASE)
        .findAll(xml).take(80).mapNotNull { match ->
            val item = match.groupValues[1]
            val url = https(field(item, "link"))?.takeIf(::trustedArticle) ?: return@mapNotNull null
            val title = field(item, "title")?.let(::clean)?.take(220)?.takeIf { it.length >= 12 } ?: return@mapNotNull null
            val description = field(item, "description") ?: return@mapNotNull null
            val excerpt = clean(description).take(360).substringBeforeLast(' ', missingDelimiterValue = clean(description).take(360))
                .takeIf { it.length >= 65 } ?: return@mapNotNull null
            val tags = Regex("<(?:media:thumbnail|media:content|enclosure)\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(item)
            val image = tags.mapNotNull { it.value.takeIf { tag ->
                tag.startsWith("<media:thumbnail", true) || attr(tag, "type")?.startsWith("image/") == true ||
                    attr(tag, "medium") == "image"
            }?.let { tag -> https(attr(tag, "url")) } }.firstOrNull()
            val cats = Regex("<category(?:\\s[^>]*)?>([\\s\\S]*?)</category>", RegexOption.IGNORE_CASE)
                .findAll(item).take(8).map { clean(it.groupValues[1].removePrefix("<![CDATA[").removeSuffix("]]>")) }.filter { it.isNotBlank() }.toList()
            WikipediaArticle(url.hashCode(), title, url, excerpt, image, ru,
                categories = cats, source = source, externalId = url,
                fullText = excerpt, attribution = source.label + " · Анонс из RSS. Полная статья на сайте источника.", editorial = true)
        }.distinctBy { it.identity }.toList()
}
