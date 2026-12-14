package com.github.terrakok.wikwok.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.github.terrakok.wikwok.LocalImageLoader
import com.github.terrakok.wikwok.LocalShareService
import com.github.terrakok.wikwok.data.WikipediaArticle
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.vectorResource
import wikwok.composeapp.generated.resources.*

internal val GlassWhite = Color.White.copy(alpha = 0.19f)
internal val FeedBlack = Color(0xFF0C0D10)
internal val LikePink = Color(0xFFFF477E)

@Composable
internal fun GlassAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    content: @Composable () -> Unit
) {
    val tint by animateColorAsState(
        if (selected) Color(0xFF60283C).copy(alpha = .8f) else Color(0xFF191B21).copy(alpha = .68f),
        tween(180)
    )
    IconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp).clip(CircleShape)
            .background(tint).border(1.dp, GlassWhite, CircleShape)
    ) { content() }
}

@Composable
fun WikipediaArticleItem(
    article: WikipediaArticle,
    isLiked: Boolean,
    onLikeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val russian = article.language.code == "ru"
    var expanded by remember(article.url) { mutableStateOf(false) }
    var pulse by remember(article.url) { mutableIntStateOf(0) }
    var showHeart by remember(article.url) { mutableStateOf(false) }
    val currentLike by rememberUpdatedState(isLiked)
    val currentToggle by rememberUpdatedState(onLikeClick)
    val share = LocalShareService.current
    val uri = LocalUriHandler.current
    val loader = LocalImageLoader.current
    val shape = RoundedCornerShape(24.dp)
    val likeScale by animateFloatAsState(if (isLiked) 1.12f else 1f, spring(dampingRatio = .58f, stiffness = 430f))
    LaunchedEffect(pulse) {
        if (pulse > 0) {
            showHeart = true
            delay(650)
            showHeart = false
        }
    }

    Box(modifier.background(FeedBlack)) {
        AsyncImage(
            model = article.thumbnail, contentDescription = null,
            imageLoader = loader, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().pointerInput(article.url) {
                detectTapGestures(onDoubleTap = {
                    if (!currentLike) currentToggle()
                    pulse++
                })
            }
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = .52f),
            .20f to Color.Transparent,
            .47f to Color.Transparent,
            1f to FeedBlack.copy(alpha = .97f)
        )))

        Row(
            Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 12.dp, bottom = 88.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(Modifier.weight(1f).clip(shape).background(FeedBlack).border(1.dp, GlassWhite, shape)) {
                // Only the local text surface gets a blur layer; the main image stays sharp.
                AsyncImage(
                    model = article.thumbnail, contentDescription = null, imageLoader = loader,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize().blur(26.dp)
                )
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    listOf(Color(0xFF17191E).copy(alpha = .82f), FeedBlack.copy(alpha = .95f))
                )))
                Column(
                    Modifier.fillMaxWidth().animateContentSize(tween(240, easing = FastOutSlowInEasing)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("W", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = .14f)).padding(horizontal = 8.dp, vertical = 4.dp))
                        Text("Wikipedia  ·  " + article.language.code.uppercase(), color = Color.White.copy(alpha = .73f), fontSize = 12.sp)
                    }
                    Text(article.title, color = Color.White, fontSize = 24.sp, lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = LocalTextStyle.current.copy(textDirection = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
                    Text(article.extract, color = Color.White.copy(alpha = .91f), fontSize = 15.sp, lineHeight = 21.sp,
                        maxLines = if (expanded) 10 else 4, overflow = TextOverflow.Ellipsis,
                        style = LocalTextStyle.current.copy(textDirection = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
                    TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                        Text(if (expanded) { if (russian) "Свернуть" else "Show less" } else { if (russian) "Подробнее" else "Show more" },
                            color = Color.White.copy(alpha = .76f), fontSize = 13.sp)
                    }
                    Surface(onClick = { uri.openUri(article.url) }, shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = .13f), modifier = Modifier.fillMaxWidth().border(1.dp, GlassWhite, RoundedCornerShape(16.dp))) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (russian) "Читать статью" else "Read article", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Icon(vectorResource(Res.drawable.ic_arrow_right), null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassAction(onClick = onLikeClick, selected = isLiked) {
                    Icon(vectorResource(if (isLiked) Res.drawable.ic_favorite_fill else Res.drawable.ic_favorite),
                        if (russian) "Избранное" else "Like", tint = if (isLiked) LikePink else Color.White,
                        modifier = Modifier.size(26.dp).graphicsLayer { scaleX = likeScale; scaleY = likeScale })
                }
                Text(if (russian) "Лайк" else "Like", color = Color.White, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                GlassAction(onClick = { share.share(article.url) }) {
                    Icon(vectorResource(Res.drawable.ic_share), if (russian) "Поделиться" else "Share", tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Text(if (russian) "Подел." else "Share", color = Color.White, fontSize = 11.sp)
            }
        }

        AnimatedVisibility(showHeart, modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(120)) + scaleIn(spring(dampingRatio = .6f, stiffness = 360f), initialScale = .35f),
            exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 1.18f)) {
            Icon(vectorResource(Res.drawable.ic_favorite_fill), null, tint = LikePink, modifier = Modifier.size(112.dp))
        }
    }
}
