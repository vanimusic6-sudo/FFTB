package com.github.terrakok.wikwok.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import org.jetbrains.compose.resources.vectorResource
import androidx.compose.material3.Icon
import wikwok.composeapp.generated.resources.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.terrakok.wikwok.likedArticlesStore

/**
 * Screen that displays all liked articles
 */
@Composable
fun LikedArticlesScreen(onOpenArticle: (com.github.terrakok.wikwok.data.WikipediaArticle) -> Unit,
    onOpenDiscussion: (com.github.terrakok.wikwok.data.WikipediaArticle) -> Unit) {
    val viewModel = viewModel { LikedArticlesViewModel(likedArticlesStore) }
    val likedArticles by viewModel.likedArticles.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState { likedArticles.size }

    // Update pager size when articles change
    LaunchedEffect(likedArticles.size) {
        if (likedArticles.isNotEmpty() && pagerState.currentPage >= likedArticles.size) {
            pagerState.scrollToPage(
                pagerState.currentPage.coerceAtMost(likedArticles.size - 1)
            )
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center
    ) {
        if (likedArticles.isEmpty()) {
            // Show a message when there are no liked articles
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Box(Modifier.size(84.dp).frost(androidx.compose.foundation.shape.RoundedCornerShape(30.dp), strong = true), contentAlignment = Alignment.Center) {
                    Icon(vectorResource(Res.drawable.ic_favorite), null, tint = Color.White.copy(alpha = .8f), modifier = Modifier.size(42.dp))
                }
                Spacer(Modifier.height(20.dp))
                Text(org.jetbrains.compose.resources.stringResource(Res.string.no_liked_articles), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(org.jetbrains.compose.resources.stringResource(Res.string.saved_hint), color = Color.White.copy(alpha = .65f), textAlign = TextAlign.Center)
            }
        } else {
            // TikTok-like fullscreen pager using VerticalPager
            VerticalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                flingBehavior = PagerDefaults.flingBehavior(state = pagerState, snapAnimationSpec = androidx.compose.animation.core.spring(dampingRatio = .93f, stiffness = 400f)),
                key = { likedArticles[it].url },
                modifier = Modifier.fillMaxSize()
            ) { pageIndex ->
                val article = likedArticles[pageIndex]
                WikipediaArticleItem(
                    article = article,
                    modifier = Modifier.fillMaxSize(),
                    isLiked = true,
                    onLikeClick = { viewModel.toggleLike(article) },
                    onOpenArticle = { onOpenArticle(article) },
                    onOpenDiscussion = { onOpenDiscussion(article) }
                )
            }
        }
    }
}