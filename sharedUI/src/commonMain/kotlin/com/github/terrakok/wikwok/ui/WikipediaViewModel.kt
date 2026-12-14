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
    private var turn = 0
    private var visible: WikipediaArticle? = null
    private var visibleSince = TimeSource.Monotonic.markNow()
    private var dwellCredited = false
    private val creditedViews = mutableSetOf<String>()
    private var currentIndex = 0

    init {
        restoreFeed(_selectedLanguage.value)
        loadMoreArticles()
    }
    private fun restoreFeed(language: Language) {
        val cached = runCatching { json.decodeFromString<List<WikipediaArticle>>(settings.getString("feed_cache_${language.code}", "[]")) }
            .getOrDefault(emptyList()).filter { it.language.code == language.code && it.identity !in engine.seenKeys() }
        _uiState.value = WikipediaUiState(articles = cached.take(24))
    }
    private fun cacheFeed() {
        val snapshot = _uiState.value.articles.drop(currentIndex + 1).take(24)
        runCatching { settings.putString("feed_cache_${_selectedLanguage.value.code}", json.encodeToString(snapshot)) }
    }
    fun changeLanguage(language: Language) {
        if (_selectedLanguage.value.code == language.code) return
        request?.cancel()
        generation++
        visible = null
        currentIndex = 0
        _selectedLanguage.value = language
        settings.putString("selected_language", json.encodeToString(language))
        restoreFeed(language)
        loadMoreArticles()
    }
    fun loadMoreArticles() {
        if (_uiState.value.isLoading) return
        val version = generation
        val language = _selectedLanguage.value
        _uiState.update { it.copy(isLoading = true, error = null) }
        request = viewModelScope.launch {
            try {
                val known = _uiState.value.articles.map { it.identity }.toSet() + engine.seenKeys()
                val collected = mutableListOf<WikipediaArticle>()
                val seed = if (_uiState.value.articles.size - currentIndex < 3) null else engine.seed(language, likedList.value, turn++)
                // Keep discovery alive even when personal interests are strong.
                val random = wikipediaService.getRandomArticles(if (_uiState.value.articles.isEmpty()) 12 else 20, language)
                collected += engine.rank(random.filterNot { it.identity in known }, likedList.value, _uiState.value.articles.takeLast(5))
                if (seed != null) {
                    try {
                        val related = wikipediaService.getRelatedArticles(seed.first, seed.second)
                        val ranked = engine.rank(related.filterNot { it.identity in known }, likedList.value, _uiState.value.articles.takeLast(5))
                        val exploration = engine.rank(collected, likedList.value, _uiState.value.articles.takeLast(5))
                        collected.clear()
                        val a = ranked.toMutableList()
                        val b = exploration.toMutableList()
                        while (a.isNotEmpty() || b.isNotEmpty()) {
                            val next = if (b.isNotEmpty() && (collected.size % 3 == 2 || a.isEmpty())) b.removeAt(0) else a.removeAt(0)
                            collected.add(next)
                        }
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { /* Random articles remain available. */ }
                }
                if (collected.isEmpty()) {
                    collected += wikipediaService.getRandomArticles(16, language).filterNot { it.identity in known }
                }
                if (version != generation) return@launch
                val fresh = collected.distinctBy { it.identity }.filterNot { it.identity in engine.seenKeys() }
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
            engine.feedback(previous, -.4f)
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
            engine.feedback(article, 2f)
        }
    }
    fun openedArticle(article: WikipediaArticle) {
        dwellCredited = true
        creditedViews.add(article.identity)
        engine.feedback(article, 4f)
    }
    fun toggleLike(article: WikipediaArticle) {
        val alreadyLiked = article.identity in likedArticles.value
        engine.feedback(article, if (alreadyLiked) -3f else 7f)
        viewModelScope.launch { likedArticlesStore.toggleLike(article) }
    }
}

data class WikipediaUiState(
    val articles: List<WikipediaArticle> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)
