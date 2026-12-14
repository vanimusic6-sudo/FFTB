package com.github.terrakok.wikwok.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.terrakok.wikwok.data.*
import com.russhwolf.settings.Settings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.Json
import kotlin.time.TimeSource

class WikipediaViewModel(
    private val wikipediaService: WikipediaService,
    private val likedArticlesStore: LikedArticlesStore,
    private val settings: Settings
) : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true }
    private val engine = RecommendationEngine(settings)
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
    private var currentIndex = 0
    private var automaticRetries = 0

    init {
        restoreFeed(_selectedLanguage.value)
        loadMoreArticles()
    }
    private fun restoreFeed(language: Language) {
        val cached = runCatching { json.decodeFromString<List<WikipediaArticle>>(settings.getString("feed_cache_v2_${language.code}", "[]")) }
            .getOrDefault(emptyList()).filter { it.language.code == language.code && it.identity !in engine.seenKeys() }
        _uiState.value = WikipediaUiState(articles = cached.take(24))
    }
    private fun cacheFeed() {
        val snapshot = _uiState.value.articles.drop(currentIndex + 1).take(24)
        runCatching { settings.putString("feed_cache_v2_${_selectedLanguage.value.code}", json.encodeToString(snapshot)) }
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
                val known = _uiState.value.articles.map { it.identity }.toSet() + engine.seenKeys()
                val batchTurn = turn++
                if (turn >= 1000000) turn = 0
                settings.putInt("fftb_catalog_turn", turn)
                val recent = _uiState.value.articles.takeLast(9)
                val seed = if (_uiState.value.articles.size - currentIndex >= 3) engine.seed(language, likedList.value, batchTurn) else null
                suspend fun safe(block: suspend () -> List<WikipediaArticle>): List<WikipediaArticle> =
                    try { withTimeoutOrNull(10000) { block() }.orEmpty() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { emptyList() }
                val results = supervisorScope {
                    val random = async { safe { wikipediaService.getRandomArticles(20, language) } }
                    val others = sourcesFor(language).filter { it != EducationSource.WIKIPEDIA }
                    val selected = if (others.size <= 2) others else listOf(others[batchTurn % others.size], others[(batchTurn + 2) % others.size]).distinct()
                    val catalogs = selected.map { source -> async { safe { wikipediaService.getRandomArticles(10, language, source, batchTurn) } } }
                    val similar = async { if (seed != null) safe { wikipediaService.getRelatedArticles(seed.first, seed.second) } else emptyList() }
                    (random.await() + catalogs.awaitAll().flatten()) to similar.await()
                }
                val available = results.first.filterNot { it.identity in known }
                val similar = results.second.filterNot { it.identity in known }
                var fresh = diverseBatch(engine.rank(available, likedList.value, recent), engine.rank(similar, likedList.value, recent), recent)
                if (fresh.isEmpty()) {
                    val extra = safe { wikipediaService.getRandomArticles(20, language) }.filterNot { it.identity in known }
                    fresh = diverseBatch(engine.rank(available + extra, likedList.value, recent), similar, recent)
                }
                if (version != generation) return@launch
                fresh = fresh.filterNot { it.identity in engine.seenKeys() }
                if (fresh.isNotEmpty()) automaticRetries = 0
                _uiState.update { it.copy(articles = it.articles + fresh, isLoading = false, error = if (fresh.isEmpty()) "No new articles" else null) }
                cacheFeed()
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
            engine.feedback(previous, -.12f)
        }
        visible = article
        visibleSince = TimeSource.Monotonic.markNow()
        dwellCredited = false
        if (article != null) {
            currentIndex = index
            engine.impression(article)
            cacheFeed()
        }
    }
    fun meaningfulView(article: WikipediaArticle) {
        if (visible?.identity == article.identity && !dwellCredited && creditedViews.add(article.identity)) {
            dwellCredited = true
            engine.feedback(article, .18f)
        }
    }
    fun openedArticle(article: WikipediaArticle) {
        dwellCredited = true
        creditedViews.add(article.identity)
        engine.feedback(article, .35f)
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
