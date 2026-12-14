package com.github.terrakok.wikwok.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.terrakok.wikwok.data.*
import com.russhwolf.settings.Settings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.Json
import kotlin.time.TimeSource

class WikipediaViewModel(
    private val wikipediaService: WikipediaService,
    private val likedArticlesStore: LikedArticlesStore,
    private val settings: Settings
) : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true }
    private val engine = RecommendationEngine(settings, viewModelScope)
    private var history = runCatching { json.decodeFromString<DiscoveryHistory>(settings.getString("fftb_discovery_history", "{}")) }.getOrDefault(DiscoveryHistory())
    private var historyWrite: Job? = null
    private val sessionShown = mutableSetOf<String>()
    private val historicalOpened = history.opened.toMutableSet()
    private fun recordHistory(article: WikipediaArticle, expanded: Boolean) {
        history = history.record(article, expanded)
        if (expanded) historicalOpened.add(article.identity)
        val snapshot = history
        historyWrite?.cancel()
        historyWrite = viewModelScope.launch(Dispatchers.Default) {
            delay(160)
            runCatching { settings.putString("fftb_discovery_history", json.encodeToString(DiscoveryHistory.serializer(), snapshot)) }
        }
    }
    private val _uiState = MutableStateFlow(WikipediaUiState())
    val uiState: StateFlow<WikipediaUiState> = _uiState.asStateFlow()
    private val likedList = likedArticlesStore.likedArticles.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val likedArticles = likedList.map { list -> list.map { it.identity }.toSet() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    private val _selectedLanguage = MutableStateFlow(runCatching {
        json.decodeFromString<Language>(settings.getString("selected_language", ""))
    }.getOrDefault(EnglishLanguage))
    val selectedLanguage = _selectedLanguage.asStateFlow()
    private var request: Job? = null
    private var generation = 0
    private var turn = settings.getInt("fftb_catalog_turn", 0).coerceIn(0, 1000000)
    private var visible: WikipediaArticle? = null
    private var visibleSince = TimeSource.Monotonic.markNow()
    private var dwellCredited = false
    private val creditedViews = mutableSetOf<String>()
    private val openedViews = mutableSetOf<String>()
    private var currentIndex = 0
    private var automaticRetries = 0
    private var cacheWrite: Job? = null

    init {
        restoreFeed(_selectedLanguage.value)
        loadMoreArticles()
    }
    private fun restoreFeed(language: Language) {
        val cached = runCatching { json.decodeFromString<List<WikipediaArticle>>(settings.getString("feed_cache_v4_${language.code}", "[]")) }
            .getOrDefault(emptyList()).filter { it.language.code == language.code && it.identity !in engine.seenKeys() && it.identity !in historicalOpened && discoveryEligible(it, it.editorial) }
        _uiState.value = WikipediaUiState(articles = cached.take(24))
    }
    private fun cacheFeed() {
        val snapshot = _uiState.value.articles.drop(currentIndex + 1).take(24)
        val key = "feed_cache_v4_${_selectedLanguage.value.code}"
        cacheWrite?.cancel()
        cacheWrite = viewModelScope.launch(Dispatchers.Default) {
            delay(250)
            runCatching { settings.putString(key, json.encodeToString(snapshot)) }
        }
    }
    fun changeLanguage(language: Language) {
        if (_selectedLanguage.value.code == language.code) return
        request?.cancel()
        generation++
        automaticRetries = 0
        visible = null
        currentIndex = 0
        _selectedLanguage.value = language
        settings.putString("selected_language", json.encodeToString(language))
        restoreFeed(language)
        loadMoreArticles()
    }
    fun retryAutomatically() {
        if (automaticRetries < 2 && !_uiState.value.isLoading) {
            automaticRetries++
            loadMoreArticles()
        }
    }
    fun loadMoreArticles() {
        if (_uiState.value.isLoading) return
        val version = generation
        val language = _selectedLanguage.value
        _uiState.update { it.copy(isLoading = true, error = null) }
        request = viewModelScope.launch {
            try {
                val batchTurn = turn++
                if (turn >= 1000000) turn = 0
                settings.putInt("fftb_catalog_turn", turn)
                suspend fun safe(block: suspend () -> List<WikipediaArticle>): List<WikipediaArticle> =
                    try { withTimeoutOrNull(16000) { block() }.orEmpty() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { emptyList() }

                var added = 0
                fun publish(discovery: List<WikipediaArticle>, related: List<WikipediaArticle> = emptyList(), limit: Int = 12) {
                    if (version != generation) return
                    val previous = _uiState.value.articles
                    val known = previous.map { it.identity }.toSet() + engine.seenKeys() + historicalOpened + sessionShown
                    val recent = previous.takeLast(9)
                    val candidates = discovery.filter { it.identity !in known && discoveryEligible(it, it.editorial) }.filterNot { a -> previous.takeLast(18).any { nearDuplicate(a, it) } }
                    val personal = related.filter { it.identity !in known && discoveryEligible(it) }.filterNot { a -> previous.takeLast(18).any { nearDuplicate(a, it) } }.take(12)
                    val fresh = diverseBatch(engine.rank(candidates, likedList.value, recent),
                        engine.rank(personal, likedList.value, recent), recent, limit)
                    if (fresh.isNotEmpty()) {
                        added += fresh.size
                        automaticRetries = 0
                        _uiState.update { it.copy(articles = it.articles + fresh, error = null) }
                        cacheFeed()
                    }
                }
                supervisorScope {
                    // Independent providers: the first useful results arrive immediately,
                    // even if the main request is slow. Related candidates are only used
                    // after gathering exploration, preserving their per-batch quota.
                    val results = Channel<Pair<Int, List<WikipediaArticle>>>(4)
                    val others = sourcesFor(language).filter { it != EducationSource.WIKIPEDIA }
                    val chosen = others.getOrNull(batchTurn % others.size.coerceAtLeast(1))
                    val seed = engine.seed(language, likedList.value, batchTurn)
                    launch { results.send(0 to safe { wikipediaService.getEditorialArticles(language, batchTurn) }) }
                    launch { results.send(1 to safe { wikipediaService.getTopicArticles(language, batchTurn) }) }
                    launch { results.send(2 to if (chosen != null) safe { wikipediaService.getRandomArticles(12, language, chosen, batchTurn) } else emptyList()) }
                    launch { results.send(3 to if (seed != null) safe { wikipediaService.getRelatedArticles(seed.first, seed.second) } else emptyList()) }
                    val discovery = mutableListOf<WikipediaArticle>()
                    var related = emptyList<WikipediaArticle>()
                    repeat(4) {
                        val (kind, items) = results.receive()
                        if (kind == 3) related = items
                        else {
                            discovery += items
                            if (added == 0 && discovery.count { discoveryEligible(it, it.editorial) } >= 4)
                                publish(discovery, limit = 8)
                        }
                    }
                    results.close()
                    publish(discovery, related, limit = (16 - added).coerceAtLeast(2))
                }
                if (added < 8) {
                    val extra = supervisorScope {
                        val a = async { safe { wikipediaService.getTopicArticles(language, batchTurn + 5) } }
                        val b = async { safe { wikipediaService.getTopicArticles(language, batchTurn + 9) } }
                        a.await() + b.await()
                    }
                    publish(extra, limit = 12)
                }
                if (added == 0) {
                    // A final independent pool, but never bypass the quality filter.
                    publish(safe { wikipediaService.getRandomArticles(20, language) })
                }
                if (version != generation) return@launch
                // Only when all fresh pools failed: replay older quality material at the tail.
                if (added == 0) {
                    val reserve = history.reserve(language, _uiState.value.articles.map { it.identity }.toSet() + sessionShown, 4)
                    if (reserve.isNotEmpty()) {
                        added += reserve.size
                        _uiState.update { it.copy(articles = it.articles + reserve) }
                    }
                }
                _uiState.update { it.copy(isLoading = false, error = if (added == 0) "No suitable articles" else null) }

            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (version == generation) _uiState.update { it.copy(isLoading = false, error = e.message ?: "Wikipedia unavailable") }
            }
        }
    }
    fun visibleArticle(article: WikipediaArticle?, index: Int) {
        if (visible?.identity == article?.identity) return
        val previous = visible
        if (article != null && previous != null && !dwellCredited && visibleSince.elapsedNow().inWholeMilliseconds < 2200) {
            engine.feedback(previous, -.18f)
        }
        visible = article
        visibleSince = TimeSource.Monotonic.markNow()
        dwellCredited = false
        if (article != null) {
            currentIndex = index
            if (sessionShown.add(article.identity)) {
                engine.impression(article)
                recordHistory(article, false)
            }
            cacheFeed()
        }
    }
    fun meaningfulView(article: WikipediaArticle) {
        if (visible?.identity == article.identity && !dwellCredited && creditedViews.add(article.identity)) {
            dwellCredited = true
            engine.feedback(article, .22f)
        }
    }
    fun openedArticle(article: WikipediaArticle) {
        dwellCredited = true
        creditedViews.add(article.identity)
        val first = article.identity !in historicalOpened
        recordHistory(article, true)
        if (first && openedViews.add(article.identity)) engine.feedback(article, .45f)
    }
    fun toggleLike(article: WikipediaArticle) {
        val alreadyLiked = article.identity in likedArticles.value
        engine.feedback(article, if (alreadyLiked) -2f else 2f)
        viewModelScope.launch { likedArticlesStore.toggleLike(article) }
    }
}

data class WikipediaUiState(
    val articles: List<WikipediaArticle> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)
