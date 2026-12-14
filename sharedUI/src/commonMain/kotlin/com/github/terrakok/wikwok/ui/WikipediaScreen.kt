package com.github.terrakok.wikwok.ui

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.absoluteValue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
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
    onOpenArticle: (com.github.terrakok.wikwok.data.WikipediaArticle) -> Unit
) {
    val viewModel = viewModel { WikipediaViewModel(wikipediaService, likedArticlesStore, settings) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val likedArticles by viewModel.likedArticles.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState { uiState.articles.size + 1 }

    // Check if we need to load more articles when user scrolls to the end
    val shouldLoadMore by remember {
        derivedStateOf {
            // Load more when we're 3 pages away from the end
            pagerState.currentPage >= uiState.articles.size - 3
        }
    }

    // Load more articles when needed
    val readyToLoadMore = shouldLoadMore && !uiState.isLoading && uiState.error == null
    LaunchedEffect(readyToLoadMore) {
        if (readyToLoadMore) {
            viewModel.loadMoreArticles()
        }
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
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary
                        )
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
                        OutlinedButton(
                            onClick = { viewModel.loadMoreArticles() }
                        ) {
                            Text(stringResource(Res.string.retry))
                        }
                    }
                }
            }

            else -> {

                // TikTok-like fullscreen pager using VerticalPager
                VerticalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize(),
                    key = { index -> uiState.articles.getOrNull(index)?.url ?: "loading" }
                ) { pageIndex ->
                    if (pageIndex < uiState.articles.size) {
                        val article = uiState.articles[pageIndex]
                        val isLiked = likedArticles.contains(article.id)
                        WikipediaArticleItem(
                            article = article,
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                val distance = (pagerState.currentPage - pageIndex + pagerState.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                                val scale = 1f - .035f * distance
                                scaleX = scale
                                scaleY = scale
                            },
                            isLiked = isLiked,
                            onLikeClick = { viewModel.toggleLike(article) },
                            onOpenArticle = { onOpenArticle(article) }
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
                                OutlinedButton(
                                    onClick = { viewModel.loadMoreArticles() }
                                ) {
                                    Text(stringResource(Res.string.retry))
                                }
                            }
                        }
                    } else if (uiState.isLoading) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(60.dp)
                            )
                        }
                    }
                }
            }
        }

        // Language selector bottom sheet
        var isBottomSheetVisible by remember { mutableStateOf(false) }
        val selectedLanguage by viewModel.selectedLanguage.collectAsStateWithLifecycle()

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

        GlassAction(
            modifier = Modifier.align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(top = 8.dp, end = 16.dp),
            onClick = { isBottomSheetVisible = true }
        ) {
            Text(selectedLanguage.code.uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}
