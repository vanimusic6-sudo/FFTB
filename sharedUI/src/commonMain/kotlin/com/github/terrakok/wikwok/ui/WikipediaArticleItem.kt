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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import wikwok.composeapp.generated.resources.*

internal val GlassWhite = Color.White.copy(alpha = 0.14f)
internal val FeedBlack = Color(0xFF090A0C)
internal val LikePink = Color(0xFFFF375F)
private val CaptionShadow = Shadow(Color.Black.copy(alpha = .8f), Offset(0f, 2f), 8f)

@Composable
internal fun GlassAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    content: @Composable () -> Unit
) {
    val tint by animateColorAsState(
        if (selected) LikePink.copy(alpha = .16f) else Color.Black.copy(alpha = .30f), tween(180)
    )
    IconButton(onClick = onClick, modifier = modifier.size(48.dp).clip(CircleShape).background(tint)) { content() }
}

@Composable
fun WikipediaArticleItem(
    article: WikipediaArticle,
    isLiked: Boolean,
    onLikeClick: () -> Unit,
    onOpenArticle: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pulse by remember(article.url) { mutableIntStateOf(0) }
    var showHeart by remember(article.url) { mutableStateOf(false) }
    val currentLike by rememberUpdatedState(isLiked)
    val currentToggle by rememberUpdatedState(onLikeClick)
    val share = LocalShareService.current
    val loader = LocalImageLoader.current
    val likeScale by animateFloatAsState(if (isLiked) 1.12f else 1f, spring(dampingRatio = .58f, stiffness = 430f))
    LaunchedEffect(pulse) {
        if (pulse > 0) {
            showHeart = true
            delay(550)
            showHeart = false
        }
    }

    BoxWithConstraints(modifier.background(FeedBlack).clip(RoundedCornerShape(0.dp))) {
        val hazeHeight = (maxHeight * .46f).coerceIn(220.dp, 420.dp)
        AsyncImage(
            model = article.thumbnail, contentDescription = null, imageLoader = loader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().pointerInput(article.url) {
                detectTapGestures(onDoubleTap = {
                    if (!currentLike) currentToggle()
                    pulse++
                })
            }
        )
        // A feathered image haze, without a rectangular card or a hard upper boundary.
        // Only this bounded bottom layer is rendered offscreen; the sharp cover stays separate.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(hazeHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(0f to Color.Transparent, .38f to Color.White, 1f to Color.White),
                    blendMode = BlendMode.DstIn
                )
            }) {
            AsyncImage(model = article.thumbnail, contentDescription = null, imageLoader = loader,
                contentScale = ContentScale.Crop, alignment = Alignment.BottomCenter,
                modifier = Modifier.fillMaxSize().blur(24.dp))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = .56f),
            .19f to Color.Transparent,
            .40f to Color.Transparent,
            .64f to Color.Black.copy(alpha = .45f),
            .82f to Color.Black.copy(alpha = .78f),
            1f to FeedBlack
        )))
        Row(
            Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 8.dp, bottom = 72.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Text("W", color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Wikipedia", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        style = LocalTextStyle.current.copy(shadow = CaptionShadow))
                    Text("·  " + article.language.code.uppercase(), color = Color.White.copy(alpha = .8f), fontSize = 12.sp)
                }
                Text(article.title, color = Color.White, fontSize = 25.sp, lineHeight = 29.sp,
                    fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(shadow = CaptionShadow,
                        textDirection = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
                Text(article.extract, color = Color.White.copy(alpha = .96f), fontSize = 15.sp, lineHeight = 21.sp,
                    maxLines = 4, overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(shadow = CaptionShadow,
                        textDirection = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
                Row(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .15f))
                    .clickable(onClick = onOpenArticle).heightIn(min = 44.dp).padding(horizontal = 15.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.read_more), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Icon(vectorResource(Res.drawable.ic_arrow_right), null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(bottom = 2.dp)) {
                ReelAction(stringResource(Res.string.like), onLikeClick) {
                    Icon(vectorResource(if (isLiked) Res.drawable.ic_favorite_fill else Res.drawable.ic_favorite),
                        null, tint = if (isLiked) LikePink else Color.White, modifier = Modifier.size(32.dp)
                            .graphicsLayer { scaleX = likeScale; scaleY = likeScale })
                }
                ReelAction(stringResource(Res.string.share), { share.share(article.url) }) {
                    Icon(vectorResource(Res.drawable.ic_share), null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                ReelAction(stringResource(Res.string.reader), onOpenArticle) {
                    Icon(vectorResource(Res.drawable.ic_reader), null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }
        }
        AnimatedVisibility(showHeart, modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(100)) + scaleIn(spring(dampingRatio = .58f, stiffness = 410f), initialScale = .35f),
            exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 1.12f)) {
            Icon(vectorResource(Res.drawable.ic_favorite_fill), null, tint = LikePink, modifier = Modifier.size(100.dp))
        }
    }
}

@Composable
private fun ReelAction(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) { icon() }
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium,
            style = LocalTextStyle.current.copy(shadow = CaptionShadow))
    }
}
