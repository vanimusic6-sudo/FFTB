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
import androidx.compose.ui.draw.clipToBounds
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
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
    FrostPress(onClick, modifier.size(46.dp), selected = selected, shape = CircleShape) { content() }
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
    val likeScale by animateFloatAsState(if (isLiked) 1.06f else 1f, FrostMotion.settle())
    val context = LocalPlatformContext.current
    val cover = remember(context, article.thumbnail) { ImageRequest.Builder(context).data(article.thumbnail).crossfade(260).build() }
    val haze = remember(context, article.thumbnail) { ImageRequest.Builder(context).data(article.thumbnail).size(240).crossfade(false).build() }
    LaunchedEffect(pulse) {
        if (pulse > 0) {
            showHeart = true
            delay(550)
            showHeart = false
        }
    }

    BoxWithConstraints(modifier.background(FeedBlack).clipToBounds()) {
        val previewLines = if (maxHeight < 600.dp) 3 else 5
        val hazeHeight = (maxHeight * .49f).coerceIn(210.dp, 410.dp)
        AsyncImage(
            model = cover, contentDescription = null, imageLoader = loader,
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
                    brush = Brush.verticalGradient(0f to Color.Transparent, .20f to Color.White.copy(alpha = .12f), .65f to Color.White, 1f to Color.White),
                    blendMode = BlendMode.DstIn
                )
            }) {
            AsyncImage(model = haze, contentDescription = null, imageLoader = loader,
                contentScale = ContentScale.Crop, alignment = Alignment.BottomCenter,
                modifier = Modifier.fillMaxSize().blur(32.dp))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = .56f),
            .19f to Color.Transparent,
            .40f to Color.Transparent,
            .64f to Color.Black.copy(alpha = .38f),
            .82f to Color.Black.copy(alpha = .67f),
            1f to FeedBlack
        )))
        Row(
            Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(start = 20.dp, end = 12.dp, bottom = 78.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Text("W", color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Wikipedia", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        style = LocalTextStyle.current.copy(shadow = CaptionShadow))
                    Text("·  " + article.language.code.uppercase(), color = Color.White.copy(alpha = .8f), fontSize = 12.sp)
                }
                Text(article.title, color = Color.White, fontSize = 27.sp, lineHeight = 31.sp,
                    fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(shadow = CaptionShadow,
                        textDirection = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
                Text(article.extract, color = Color.White.copy(alpha = .96f), fontSize = 15.sp, lineHeight = 22.sp,
                    maxLines = previewLines, overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(shadow = CaptionShadow,
                        textDirection = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
                FrostPress(onOpenArticle, modifier = Modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(50)) {
                    Row(Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.read_more), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Icon(vectorResource(Res.drawable.ic_arrow_right), null, tint = Color.White, modifier = Modifier.size(17.dp))
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 4.dp)) {
                ReelAction(stringResource(Res.string.like), onLikeClick) {
                    Icon(vectorResource(if (isLiked) Res.drawable.ic_favorite_fill else Res.drawable.ic_favorite),
                        null, tint = if (isLiked) LikePink else Color.White, modifier = Modifier.size(29.dp)
                            .graphicsLayer { scaleX = likeScale; scaleY = likeScale })
                }
                ReelAction(stringResource(Res.string.share), { share.share(article.url) }) {
                    Icon(vectorResource(Res.drawable.ic_share), null, tint = Color.White, modifier = Modifier.size(27.dp))
                }
                ReelAction(stringResource(Res.string.reader), onOpenArticle) {
                    Icon(vectorResource(Res.drawable.ic_reader), null, tint = Color.White, modifier = Modifier.size(27.dp))
                }
            }
        }
        AnimatedVisibility(showHeart, modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(FrostMotion.fade()) + scaleIn(FrostMotion.settle(), initialScale = .58f),
            exit = fadeOut(FrostMotion.fade()) + scaleOut(FrostMotion.fade(), targetScale = 1.08f)) {
            Icon(vectorResource(Res.drawable.ic_favorite_fill), null, tint = LikePink, modifier = Modifier.size(100.dp))
        }
    }
}

@Composable
private fun ReelAction(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FrostPress(onClick, modifier = Modifier.size(46.dp), description = label, shape = CircleShape) { icon() }
        Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium,
            style = LocalTextStyle.current.copy(shadow = CaptionShadow))
    }
}
