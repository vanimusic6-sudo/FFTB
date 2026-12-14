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
    ARTIC("Art Institute of Chicago");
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
    "en" -> EducationSource.entries
    "ru", "de", "fr", "it", "es", "pt", "nl", "pl", "zh", "uk", "sv", "fa", "he" ->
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
        else -> emptyList()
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
