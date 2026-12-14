
package com.github.terrakok.wikwok.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.russhwolf.settings.Settings
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Serializable
internal data class DiscoveryHistory(
    val opened: List<String> = emptyList(),
    val archive: List<WikipediaArticle> = emptyList()
) {
    fun record(article: WikipediaArticle, expanded: Boolean): DiscoveryHistory =
        copy(
            opened = if (expanded) (opened.filterNot { it == article.identity } + article.identity).takeLast(3000) else opened,
            archive = (archive.filterNot { it.identity == article.identity } +
                article.copy(fullText = if (article.source.isWiki) null else article.fullText?.take(16000))).takeLast(120)
        )
    // The visible page and any queued items are never moved or duplicated.
    fun reserve(language: Language, excluded: Set<String>, count: Int): List<WikipediaArticle> {
        val expanded = opened.toSet()
        return archive.filter { it.language.code == language.code && it.identity !in excluded && discoveryEligible(it, it.editorial) }
            .sortedBy { if (it.identity in expanded) 1 else 0 }.take(count)
    }
}

/** Shared by feed, saved items and search reader; all record calls are on the UI thread. */
internal class DiscoveryHistoryStore(private val settings: Settings) {
    private val json = Json { ignoreUnknownKeys = true }
    var current = runCatching { json.decodeFromString<DiscoveryHistory>(settings.getString("fftb_discovery_history", "{}")) }.getOrDefault(DiscoveryHistory())
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private var write: Job? = null
    fun record(article: WikipediaArticle, expanded: Boolean): Boolean {
        val fresh = expanded && article.identity !in current.opened
        if (expanded && !fresh && current.archive.any { it.identity == article.identity }) return false
        current = current.record(article, expanded)
        val snapshot = current
        write?.cancel()
        write = scope.launch {
            delay(120)
            lock.withLock {
                runCatching { settings.putString("fftb_discovery_history", json.encodeToString(DiscoveryHistory.serializer(), snapshot)) }
            }
        }
        return fresh
    }
}

/** Keep the current card stable; push old, still queued articles behind new ones. */
internal fun appendDiscovery(existing: List<WikipediaArticle>, incoming: List<WikipediaArticle>, currentIndex: Int, old: Set<String>): List<WikipediaArticle> {
    if (existing.isEmpty()) return incoming.distinctBy { it.identity }
    val fixedCount = (currentIndex + 1).coerceIn(0, existing.size)
    val prefix = existing.take(fixedCount)
    val (deferred, pending) = existing.drop(fixedCount).partition { it.identity in old }
    return (prefix + pending + incoming + deferred).distinctBy { it.identity }
}
