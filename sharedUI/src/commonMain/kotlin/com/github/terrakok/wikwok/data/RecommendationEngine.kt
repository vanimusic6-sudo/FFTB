package com.github.terrakok.wikwok.data

import com.russhwolf.settings.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

internal val WikipediaArticle.identity: String get() = if (source == EducationSource.WIKIPEDIA) "${language.code}:$id" else "${source.name}:${language.code}:${externalId ?: id.toString()}"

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
    val seeds: List<WikipediaArticle> = emptyList(),
    val evidence: Map<String, Float> = emptyMap(),
    val topicEvidence: Map<String, Float> = emptyMap(),
    val topicSamples: Map<String, Int> = emptyMap()
)

/** Bounded, on-device profile. Scores are language-specific; no remote tracking. */
internal class RecommendationEngine(private val settings: Settings, private val scope: CoroutineScope) {
    private val json = Json { ignoreUnknownKeys = true }
    private var profile = runCatching { settings.getStringOrNull("fftb_interests_v2")?.let { json.decodeFromString<InterestProfile>(it) } ?: InterestProfile(seen = json.decodeFromString<InterestProfile>(settings.getString("fftb_interests_v1", "{}")).seen) }.getOrDefault(InterestProfile())
    private fun features(article: WikipediaArticle): List<String> {
        val categories = article.categories.filter(::usefulCategory).map { "c:" + article.language.code + ":" + it.lowercase() }
        val words = article.title.lowercase().map { if (it.isLetter()) it else ' ' }.joinToString("").split(' ').filter { it.length >= 4 }.take(5).map { "w:" + article.language.code + ":" + it }
        return (categories + words).distinct()
    }
    private var write: Job? = null
    private fun persist() {
        val snapshot = profile
        write?.cancel()
        write = scope.launch(Dispatchers.Default) {
            delay(180)
            runCatching { settings.putString("fftb_interests_v2", json.encodeToString(InterestProfile.serializer(), snapshot)) }
        }
    }
    fun impression(article: WikipediaArticle) {
        profile = profile.copy(seen = (profile.seen.filterNot { it == article.identity } + article.identity).takeLast(1500))
        persist()
    }
    fun feedback(article: WikipediaArticle, amount: Float) {
        val weights = profile.weights.mapValues { it.value * .98f }.toMutableMap()
        val features = features(article)
        val evidence = profile.evidence.toMutableMap()
        val existed = evidence.containsKey(article.identity)
        val before = evidence[article.identity] ?: 0f
        val after = (before + amount).coerceIn(-1f, 3f)
        features.forEach { key -> weights[key] = ((weights[key] ?: 0f) + (after - before) / kotlin.math.sqrt(features.size.coerceAtLeast(1).toFloat())).coerceIn(-3f, 5f) }
        evidence[article.identity] = after
        val topic = article.language.code + ":" + topicOf(article)
        val topicEvidence = profile.topicEvidence.toMutableMap()
        val topicSamples = profile.topicSamples.toMutableMap()
        topicEvidence[topic] = ((topicEvidence[topic] ?: 0f) * .99f + after - before).coerceIn(-8f, 12f)
        if (!existed) topicSamples[topic] = ((topicSamples[topic] ?: 0) + 1).coerceAtMost(100)
        val seeds = if (after >= .8f) (listOf(article.copy(fullText = null)) + profile.seeds.filterNot { it.identity == article.identity }).take(24)
            else profile.seeds.filterNot { it.identity == article.identity }
        profile = profile.copy(weights = weights.entries.sortedByDescending { kotlin.math.abs(it.value) }.take(300).associate { it.toPair() },
            seeds = seeds, evidence = evidence.entries.toList().takeLast(600).associate { it.toPair() },
            topicEvidence = topicEvidence, topicSamples = topicSamples)
        persist()
    }
    fun seenKeys() = profile.seen.toSet()
    fun seed(language: Language, likes: List<WikipediaArticle>, turn: Int): Pair<WikipediaArticle, String?>? {
        val pool = (likes.asReversed() + profile.seeds).filter { it.language.code == language.code && it.source.isWiki }.distinctBy { it.identity }.take(24)
        val supported = supportedSeeds(pool).filter { a -> pool.count { b -> b.identity != a.identity && specificSimilarity(a, b) } >= 1 }
        if (supported.isEmpty()) return null
        return supported[turn % supported.size] to null
    }
    fun rank(candidates: List<WikipediaArticle>, liked: List<WikipediaArticle>, recent: List<WikipediaArticle>, explorationSeed: Int = 0): List<WikipediaArticle> {
        val likedFeatures = liked.takeLast(30).flatMap(::features).groupingBy { it }.eachCount()
        fun score(article: WikipediaArticle): Float {
            val keys = features(article)
            val interest = keys.sumOf { ((profile.weights[it] ?: 0f) + (likedFeatures[it] ?: 0).coerceAtMost(3) * .35f).toDouble() }.toFloat()
            val quality = editorialScore(article)
            val overlap = recent.takeLast(5).count { relatedTopics(it, article) }
            val topic = article.language.code + ":" + topicOf(article)
            val samples = profile.topicSamples[topic] ?: 0
            val affinity = if (samples >= 3 && topicOf(article) != "other") ((profile.topicEvidence[topic] ?: 0f) / (samples + 4)).coerceIn(-.65f, .65f) else 0f
            // Stable small exploration bonus changes ordering without promoting rejected items.
            val novelty = Random(explorationSeed xor article.identity.hashCode()).nextFloat() * .65f
            return (interest / keys.size.coerceAtLeast(1)).coerceIn(-.65f, .65f) + affinity + quality - overlap * .9f + novelty
        }
        // Ranking only. Diversity is handled once by the batch selector, not
        // twice (the old second pass occasionally pulled the worst item forward).
        return candidates.distinctBy { it.identity }.map { it to score(it) }
            .sortedByDescending { it.second }.map { it.first }
    }
}

private val topicTerms = mapOf(
    "space" to listOf("astronom", "planet", "galax", "nebula", "космос", "астроном", "планет", "галактик"),
    "biology" to listOf("biology", "species", "animal", "plant", "genus", "биолог", "растени", "животн", "насеком"),
    "technology" to listOf("comput", "software", "engineer", "technology", "программ", "компьют", "технолог", "инженер"),
    "history" to listOf("history", "ancient", "archaeolog", "истори", "древн", "археолог"),
    "geography" to listOf("geograph", "municipal", "district", "village", "settlement", "географ", "район", "посел", "деревн", "город"),
    "art" to listOf("painting", "sculpture", "artist", "music", "искусств", "живопис", "скульптур", "музык"),
    "physics" to listOf("physics", "chemical", "quantum", "mathemat", "физик", "хими", "квант", "математ"),
    "society" to listOf("politic", "government", "econom", "society", "политик", "правительств", "эконом", "обществ")
)
internal fun topicOf(a: WikipediaArticle): String {
    if (a.source == EducationSource.NASA) return "space"
    if (a.source == EducationSource.ARTIC) return "art"
    if (a.source == EducationSource.WIKIVOYAGE || a.source == EducationSource.ATLAS_OBSCURA) return "geography"
    if (a.source == EducationSource.ARZAMAS) return "history"
    if (a.source == EducationSource.AEON) return "society"
    val text = (a.categories.joinToString(" ") + " " + a.title + " " + a.extract.take(500)).lowercase()
    return topicTerms.entries.map { (topic, terms) -> topic to terms.count { text.contains(it) } }
        .maxByOrNull { it.second }?.takeIf { it.second > 0 }?.first ?: "other"
}
private val genericTopicWords = setOf("about", "which", "their", "these", "those", "other", "first", "known", "being",
    "detailed", "educational", "properties", "article", "information", "который", "которые", "является", "также",
    "находится", "других", "первый", "известен", "составляет", "согласно", "статья", "сведения")
internal fun specificSimilarity(a: WikipediaArticle, b: WikipediaArticle): Boolean {
    val ac = a.categories.filter(::usefulCategory).map { it.substringAfter(':').lowercase() }.toSet()
    val bc = b.categories.filter(::usefulCategory).map { it.substringAfter(':').lowercase() }.toSet()
    if (ac.intersect(bc).isNotEmpty()) return true
    fun words(a: WikipediaArticle) = (a.title + " " + a.extract.take(420)).lowercase().map { if (it.isLetter()) it else ' ' }.joinToString("").split(' ').filter { it.length >= 5 && it !in genericTopicWords }.toSet()
    val aw = words(a); val bw = words(b)
    val common = aw.intersect(bw).size
    if (common >= 3 && common.toFloat() / minOf(aw.size, bw.size).coerceAtLeast(1) >= .26f) return true
    return false
}
/** Cross-provider duplicates: title equality or a high overlap of substantive lead words.
 * Unlike broad topic similarity, this does not suppress independent articles on the same subject. */
internal fun nearDuplicate(a: WikipediaArticle, b: WikipediaArticle): Boolean {
    if (a.identity == b.identity) return true
    fun tokens(value: String) = value.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }
        .joinToString("").split(' ').filter { it.length >= 4 && it !in genericTopicWords }.toSet()
    val at = tokens(a.title); val bt = tokens(b.title)
    if (at.isNotEmpty() && at == bt && a.source != b.source) return true
    if (a.title.equals(b.title, ignoreCase = true) && a.language.code == b.language.code) return true
    val aw = tokens(a.extract.take(900)); val bw = tokens(b.extract.take(900))
    val shared = aw.intersect(bw).size
    return shared >= 8 && shared.toFloat() / minOf(aw.size, bw.size).coerceAtLeast(1) >= .78f
}
internal fun relatedTopics(a: WikipediaArticle, b: WikipediaArticle): Boolean =
    specificSimilarity(a, b) || (topicOf(a) != "other" && topicOf(a) == topicOf(b))
internal fun supportedSeeds(pool: List<WikipediaArticle>): List<WikipediaArticle> =
    pool.distinctBy { it.identity }.filter { a -> pool.any { b -> b.identity != a.identity && relatedTopics(a, b) } }

internal fun diverseBatch(ranked: List<WikipediaArticle>, related: List<WikipediaArticle>, recent: List<WikipediaArticle>, limit: Int = 12): List<WikipediaArticle> {
    val personalIds = related.map { it.identity }.toSet()
    val pool = (ranked + related.take(2)).distinctBy { it.identity }.toMutableList()
    val out = mutableListOf<WikipediaArticle>()
    var personalized = 0
    while (out.size < limit && pool.isNotEmpty()) {
        val history = (recent + out).takeLast(3)
        val valid = pool.filter { a ->
            (!personalIds.contains(a.identity) || personalized < 2) &&
                history.none { relatedTopics(it, a) } &&
                (recent.takeLast(9) + out).count { relatedTopics(it, a) } < 3
        }
        // Exploration can relax diversity when the candidate pool is exhausted.
        // Never relax the personalized quota or let related search results fill the tail.
        val eligible = if (valid.isNotEmpty()) valid else {
            val exploration = pool.filterNot { it.identity in personalIds }
            val relaxed = exploration.filter { a -> history.takeLast(1).none { relatedTopics(it, a) } }
            relaxed.ifEmpty { exploration }
        }
        if (eligible.isEmpty()) break
        val lastSource = history.lastOrNull()?.source
        val repeatedSource = history.takeLast(2).size == 2 && history.takeLast(2).all { it.source == lastSource }
        val allowed = if (repeatedSource) eligible.filter { it.source != lastSource }.ifEmpty { eligible } else eligible
        val sourceCounts = (recent.takeLast(6) + out).groupingBy { it.source }.eachCount()
        val candidates = allowed.sortedWith(compareBy<WikipediaArticle> { a ->
            (recent.takeLast(6) + out.takeLast(6)).count { relatedTopics(it, a) }
        }.thenBy { (sourceCounts[it.source] ?: 0).coerceAtMost(3) })
        val wantPersonal = out.size % 6 == 4 && personalized < 2
        val next = if (wantPersonal) candidates.firstOrNull { it.identity in personalIds } ?: candidates.first()
            else candidates.firstOrNull { it.identity !in personalIds } ?: break
        if (next.identity in personalIds) personalized++
        out.add(next); pool.removeAll { nearDuplicate(it, next) }
    }
    return out
}
