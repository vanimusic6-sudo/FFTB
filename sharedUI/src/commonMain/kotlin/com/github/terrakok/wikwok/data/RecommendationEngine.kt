package com.github.terrakok.wikwok.data

import com.russhwolf.settings.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.ln

internal val WikipediaArticle.identity: String get() = "${language.code}:$id"

internal fun usefulCategory(value: String): Boolean {
    val v = value.substringAfter(':').lowercase()
    return v.length in 3..110 && listOf("articles ", "pages ", "wikipedia", "wikidata", "статьи ", "страницы ",
        "википедия", "викиданные", "уточнение", "шаблон", "maintenance", "stub", "заготовки")
        .none { v.contains(it) }
}

@Serializable
internal data class InterestProfile(
    val weights: Map<String, Float> = emptyMap(),
    val seen: List<String> = emptyList(),
    val seeds: List<WikipediaArticle> = emptyList()
)

/** Bounded, on-device profile. Scores are language-specific; no remote tracking. */
internal class RecommendationEngine(private val settings: Settings) {
    private val json = Json { ignoreUnknownKeys = true }
    private var profile = runCatching { json.decodeFromString<InterestProfile>(settings.getString("fftb_interests_v1", "{}")) }.getOrDefault(InterestProfile())
    private fun features(article: WikipediaArticle): List<String> {
        val categories = article.categories.filter(::usefulCategory).map { "c:" + article.language.code + ":" + it.lowercase() }
        val words = article.title.lowercase().map { if (it.isLetter()) it else ' ' }.joinToString("").split(' ').filter { it.length >= 4 }.take(5).map { "w:" + article.language.code + ":" + it }
        return (categories + words).distinct()
    }
    private fun persist() {
        runCatching { settings.putString("fftb_interests_v1", json.encodeToString(InterestProfile.serializer(), profile)) }
    }
    fun impression(article: WikipediaArticle) {
        profile = profile.copy(seen = (profile.seen.filterNot { it == article.identity } + article.identity).takeLast(600))
        persist()
    }
    fun feedback(article: WikipediaArticle, amount: Float) {
        val weights = profile.weights.mapValues { it.value * .995f }.toMutableMap()
        val features = features(article)
        features.forEach { key ->
            val contribution = if (key.startsWith("c:")) amount else amount * .55f
            weights[key] = ((weights[key] ?: 0f) + contribution).coerceIn(-8f, 24f)
        }
        val seeds = if (amount >= 2f) (listOf(article) + profile.seeds.filterNot { it.identity == article.identity }).take(18) else profile.seeds
        profile = profile.copy(weights = weights.entries.sortedByDescending { kotlin.math.abs(it.value) }.take(350).associate { it.toPair() }, seeds = seeds)
        persist()
    }
    fun seenKeys() = profile.seen.toSet()
    fun seed(language: Language, likes: List<WikipediaArticle>, turn: Int): Pair<WikipediaArticle, String?>? {
        val pool = (likes.asReversed() + profile.seeds).filter { it.language.code == language.code }.distinctBy { it.identity }.take(10)
        if (pool.isEmpty()) return null
        val seed = pool[turn % pool.size]
        val categories = seed.categories.filter(::usefulCategory).sortedByDescending {
            profile.weights["c:${language.code}:${it.lowercase()}"] ?: 0f
        }.take(5)
        return seed to categories.getOrNull(if (categories.isEmpty()) 0 else (turn / pool.size) % categories.size)
    }
    fun rank(candidates: List<WikipediaArticle>, liked: List<WikipediaArticle>, recent: List<WikipediaArticle>): List<WikipediaArticle> {
        val likedFeatures = liked.takeLast(30).flatMap(::features).groupingBy { it }.eachCount()
        fun score(article: WikipediaArticle): Float {
            val keys = features(article)
            val interest = keys.sumOf { ((profile.weights[it] ?: 0f) + (likedFeatures[it] ?: 0) * 2f).toDouble() }.toFloat()
            val quality = ln(article.extract.length.coerceIn(45, 800).toDouble()).toFloat() * .65f
            val overlap = recent.takeLast(5).count { other -> other.categories.intersect(article.categories.toSet()).isNotEmpty() }
            return interest / kotlin.math.sqrt(keys.size.coerceAtLeast(1).toFloat()) + quality - overlap * 1.2f
        }
        val remaining = candidates.distinctBy { it.identity }.sortedByDescending(::score).toMutableList()
        val result = mutableListOf<WikipediaArticle>()
        while (remaining.isNotEmpty()) {
            val used = result.takeLast(3).flatMap { it.categories }.toSet()
            val index = if (result.size % 4 == 3) remaining.indexOfLast { it.categories.none { c -> c in used } }.coerceAtLeast(0)
                else remaining.indexOfFirst { it.categories.none { c -> c in used } }.coerceAtLeast(0)
            result.add(remaining.removeAt(index))
        }
        return result
    }
}
