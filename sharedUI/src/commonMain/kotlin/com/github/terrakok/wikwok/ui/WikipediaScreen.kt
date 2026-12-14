package com.github.terrakok.wikwok.ui

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.absoluteValue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import com.github.terrakok.wikwok.LocalImageLoader
import com.github.terrakok.wikwok.data.identity
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.terrakok.wikwok.data.popularLanguages
import com.github.terrakok.wikwok.likedArticlesStore
import com.github.terrakok.wikwok.settings
import com.github.terrakok.wikwok.wikipediaService
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import wikwok.composeapp.generated.resources.*

/**
 * Main screen for displaying Wikipedia articles in a TikTok-like fullscreen format
 */
@Composable
fun WikipediaScreen(
    active: Boolean = true,
    onSearch: (String) -> Unit,
    onOpenArticle: (com.github.terrakok.wikwok.data.WikipediaArticle) -> Unit,
    onOpenDiscussion: (com.github.terrakok.wikwok.data.WikipediaArticle) -> Unit
) {
    val viewModel = viewModel { WikipediaViewModel(wikipediaService, likedArticlesStore, settings) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val likedArticles by viewModel.likedArticles.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState { uiState.articles.size + 1 }
    val loader = LocalImageLoader.current
    val context = LocalPlatformContext.current
    val settled = uiState.articles.getOrNull(pagerState.settledPage)
    LaunchedEffect(active, settled?.identity) {
        if (!active) { viewModel.visibleArticle(null, 0); return@LaunchedEffect }
        viewModel.visibleArticle(settled, pagerState.settledPage)
        if (settled != null) { delay(7000); viewModel.meaningfulView(settled) }
    }
    LaunchedEffect(active, pagerState.settledPage, uiState.articles.size) {
        if (active) {
            uiState.articles.drop(pagerState.settledPage + 1).take(2).forEach { article ->
                feedArtworkRepository.load(context, loader, article)
            }
        }
    }

    // Key on queue size and position, not on a boolean that can stay true
    // across two successive batches. Errors are retried with bounded backoff.
    val nearEnd = pagerState.currentPage >= uiState.articles.size - 6
    LaunchedEffect(active, nearEnd, uiState.articles.size, uiState.isLoading, uiState.error) {
        if (!active || !nearEnd || uiState.isLoading) return@LaunchedEffect
        if (uiState.error == null) viewModel.loadMoreArticles()
        else { delay(1800); viewModel.retryAutomatically() }
    }

    LaunchedEffect(uiState.articles.size) {
        if (uiState.articles.isEmpty()) pagerState.scrollToPage(0)
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        when {
            uiState.articles.isEmpty() && uiState.isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        FrostLoading()
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(Res.string.loading),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            uiState.error != null && uiState.articles.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(Res.string.error_loading),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        FrostButton(stringResource(Res.string.retry), { viewModel.loadMoreArticles() })
                    }
                }
            }

            else -> {

                // TikTok-like fullscreen pager using VerticalPager
                VerticalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    flingBehavior = PagerDefaults.flingBehavior(state = pagerState, snapAnimationSpec = androidx.compose.animation.core.spring(dampingRatio = .93f, stiffness = 400f)),
                    modifier = Modifier.fillMaxSize(),
                    key = { index -> uiState.articles.getOrNull(index)?.url ?: "loading" }
                ) { pageIndex ->
                    if (pageIndex < uiState.articles.size) {
                        val article = uiState.articles[pageIndex]
                        val isLiked = likedArticles.contains(article.identity)
                        WikipediaArticleItem(
                            article = article,
                            modifier = Modifier.fillMaxSize(),
                            isLiked = isLiked,
                            onLikeClick = { viewModel.toggleLike(article) },
                            onOpenArticle = { viewModel.openedArticle(article); onOpenArticle(article) },
                            onOpenDiscussion = { onOpenDiscussion(article) }
                        )
                    } else if (uiState.error != null) {
                        // Error UI for pagination failures
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                            ) {
                                Icon(
                                    imageVector = vectorResource(Res.drawable.ic_heart_broken),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(60.dp)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = stringResource(Res.string.error_loading),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                FrostButton(stringResource(Res.string.retry), { viewModel.loadMoreArticles() })
                            }
                        }
                    } else if (uiState.isLoading) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            FrostLoading()
                        }
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            FrostButton(stringResource(Res.string.retry), { viewModel.loadMoreArticles() })
                        }
                    }
                }
            }
        }

        // Language selector bottom sheet
        var isBottomSheetVisible by remember { mutableStateOf(false) }
        val selectedLanguage by viewModel.selectedLanguage.collectAsStateWithLifecycle()
        var previousLanguage by remember { mutableStateOf(selectedLanguage.code) }
        LaunchedEffect(selectedLanguage.code) {
            if (previousLanguage != selectedLanguage.code) {
                previousLanguage = selectedLanguage.code
                pagerState.scrollToPage(0)
            }
        }

        LanguageSelectorBottomSheet(
            isVisible = isBottomSheetVisible,
            selectedLanguage = selectedLanguage,
            languages = popularLanguages,
            onLanguageSelected = {
                viewModel.changeLanguage(it)
                isBottomSheetVisible = false
            },
            onDismiss = { isBottomSheetVisible = false }
        )

        Row(
            Modifier.align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(top = 6.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FrostPress({ onSearch(selectedLanguage.code) }, Modifier.size(44.dp),
                description = stringResource(Res.string.search_articles), glass = false) {
                Icon(vectorResource(Res.drawable.ic_search), null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            FrostPress({ isBottomSheetVisible = true }, Modifier.height(44.dp),
                description = stringResource(Res.string.select_language), glass = false) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp)) {
                    Icon(vectorResource(Res.drawable.ic_language), null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Text(selectedLanguage.code.uppercase(), color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                }
            }
        }
    }
}
