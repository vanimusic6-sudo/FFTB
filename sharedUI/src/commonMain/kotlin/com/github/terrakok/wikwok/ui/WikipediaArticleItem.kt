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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.asPainter
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.lerp
import coil3.compose.LocalPlatformContext
import com.github.terrakok.wikwok.LocalImageLoader
import com.github.terrakok.wikwok.LocalShareService
import com.github.terrakok.wikwok.data.WikipediaArticle
import com.github.terrakok.wikwok.data.ArticleDigest
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import wikwok.composeapp.generated.resources.*

internal val GlassWhite = Color.White.copy(alpha = .12f)
internal val FeedBlack = Color(0xFF0A0B0D)
internal val LikePink = Color(0xFFFF375F)
private val CaptionShadow = Shadow(Color.Black.copy(alpha = .75f), Offset(0f, 2f), 5f)

@Composable
internal fun GlassAction(onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false, content: @Composable () -> Unit) {
    FrostPress(onClick, modifier.size(48.dp), selected = selected, glass = false, shape = CircleShape) { content() }
}

internal fun isImmersiveCover(width: Int?, height: Int?, screenAspect: Float): Boolean {
    if (width == null || height == null || width <= 0 || height <= 0) return false
    val aspect = width.toFloat() / height
    // Do not crop maps, symbols, panoramas and other editorial images by default.
    return aspect in (screenAspect * .70f)..(screenAspect * 1.25f)
}

@Composable
fun WikipediaArticleItem(
    article: WikipediaArticle,
    isLiked: Boolean,
    onLikeClick: () -> Unit,
    onOpenArticle: () -> Unit,
    onOpenDiscussion: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalPlatformContext.current
    val loader = LocalImageLoader.current
    val share = LocalShareService.current
    val digest = remember(article.title, article.extract) { ArticleDigest.preview(article.extract, article.title) }
    var artwork by remember(article.url) { mutableStateOf<FeedArtwork?>(null) }
    var imageFailed by remember(article.url) { mutableStateOf(false) }
    var imageAttempt by remember(article.url) { mutableIntStateOf(0) }
    LaunchedEffect(article.url, imageAttempt) {
        imageFailed = false
        artwork = feedArtworkRepository.load(context, loader, article)
        imageFailed = artwork == null
    }
    val arrival = animateFloatAsState(if (artwork != null) 1f else 0f,
        tween(420, easing = FrostMotion.easing), label = "artwork-and-tone")
    var pulse by remember(article.url) { mutableIntStateOf(0) }
    var burst by remember(article.url) { mutableIntStateOf(0) }
    var pending by remember(article.url) { mutableStateOf(false) }
    val currentLike by rememberUpdatedState(isLiked)
    val currentToggle by rememberUpdatedState(onLikeClick)
    val sideScale = remember(article.url) { Animatable(1f) }
    val burstProgress = remember(article.url) { Animatable(1f) }
    var burstVisible by remember(article.url) { mutableStateOf(false) }

    // All persistent state still comes from the liked-article store. Prevent a
    // second gesture from toggling the same article while a write is pending.
    val toggle: () -> Unit = {
        if (!pending) {
            pending = true
            if (!currentLike) pulse++
            currentToggle()
        }
    }
    LaunchedEffect(isLiked) { pending = false }
    LaunchedEffect(pending) {
        if (pending) { delay(550); pending = false }
    }
    LaunchedEffect(pulse) {
        if (pulse > 0) {
            sideScale.animateTo(1f, keyframes {
                durationMillis = 340
                .91f at 65
                1.16f at 155
                1f at 340
            })
        }
    }
    LaunchedEffect(burst) {
        if (burst > 0) {
            burstProgress.snapTo(0f)
            burstVisible = true
            burstProgress.animateTo(1f, tween(590, easing = LinearEasing))
            burstVisible = false
        }
    }

    BoxWithConstraints(modifier.background(FeedBlack).clipToBounds()) {
        val compact = maxHeight < 610.dp
        val previewLines = if (compact) 4 else 5
        val media = artwork
        val naturalAspect = media?.let { it.image.width.toFloat() / it.image.height.coerceAtLeast(1) }
            ?: if ((article.thumbnailWidth ?: 0) > 0 && (article.thumbnailHeight ?: 0) > 0)
                article.thumbnailWidth!!.toFloat() / article.thumbnailHeight!! else 1f
        val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
        val topSpace = topInset + 56.dp
        val artworkArea = (maxHeight * if (compact) .44f else .53f).coerceAtLeast(120.dp)
        val imageHeight = (maxWidth / naturalAspect.coerceAtLeast(.05f)).coerceIn(100.dp, artworkArea)
        val imageTop = topSpace + (artworkArea - imageHeight) / 2
        val visibleAspect = maxWidth.value / imageHeight.value.coerceAtLeast(1f)
        val tone = remember(media, visibleAspect) { artworkTone(media, visibleAspect) }
        val start = (imageTop.value / maxHeight.value.coerceAtLeast(1f)).coerceIn(.01f, .90f)
        val finish = ((imageTop + imageHeight).value / maxHeight.value.coerceAtLeast(1f)).coerceIn(start + .01f, .96f)
        val painter = remember(media, context) { media?.image?.asPainter(context) }

        // One arrival progress for the actual photo and the palette derived from it.
        // No second blurred bitmap and no offscreen full-height blur pass.
        Box(Modifier.fillMaxSize().pointerInput(article.url) {
            detectTapGestures(onDoubleTap = {
                if (!currentLike) toggle() else pulse++
                burst++
            })
        }) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = arrival.value }) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to lerp(tone.top, FeedBlack, .58f),
                    start to tone.top,
                    finish to tone.bottom,
                    (finish + (1f - finish) * .58f) to tone.floor,
                    1f to FeedBlack
                )))
                if (painter != null) {
                    Image(painter = painter, contentDescription = article.title, contentScale = ContentScale.Crop,
                        modifier = Modifier.align(Alignment.TopCenter).offset(y = imageTop)
                            .fillMaxWidth().height(imageHeight).matteSeam(tone))
                }
            }
            // Scrims protect text contrast without obscuring the entire photograph.
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha = .36f),
                .17f to Color.Transparent,
                .49f to Color.Transparent,
                .69f to Color.Black.copy(alpha = .22f),
                .88f to Color.Black.copy(alpha = .53f),
                1f to Color.Black.copy(alpha = .74f)
            )))
            if (media == null) {
                Box(Modifier.align(Alignment.TopCenter).offset(y = imageTop).fillMaxWidth().height(imageHeight),
                    contentAlignment = Alignment.Center) {
                    if (imageFailed) {
                        FrostPress({ imageAttempt++ }, glass = false) {
                            Text(stringResource(Res.string.retry_image), color = Color.White.copy(alpha = .76f),
                                fontSize = 14.sp, modifier = Modifier.padding(14.dp))
                        }
                    } else FrostLoading()
                }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(start = 20.dp, end = 72.dp, bottom = 76.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (article.source.isWiki) "W" else if (article.source.name == "NASA") "N" else "A", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        style = LocalTextStyle.current.copy(shadow = CaptionShadow))
                    Text(article.source.labelFor(article.language), color = Color.White.copy(alpha = .84f), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                        style = LocalTextStyle.current.copy(shadow = CaptionShadow))
                    Text("·  " + article.language.code.uppercase(), color = Color.White.copy(alpha = .65f), fontSize = 11.sp)
                }
                Text(article.title, color = Color.White, fontSize = if (compact) 23.sp else 26.sp,
                    lineHeight = if (compact) 27.sp else 30.sp, fontWeight = FontWeight.Bold, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, style = LocalTextStyle.current.copy(shadow = CaptionShadow,
                        textDirection = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
                Text(digest.ifBlank { stringResource(Res.string.digest_unavailable) }, color = Color.White.copy(alpha = .90f), fontSize = 15.sp, lineHeight = 21.sp,
                    maxLines = previewLines, overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(shadow = CaptionShadow,
                        textDirection = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
                FrostPress(onOpenArticle, Modifier.heightIn(min = 44.dp), glass = false, shape = RoundedCornerShape(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(stringResource(Res.string.read_digest), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Icon(vectorResource(Res.drawable.ic_arrow_right), null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(end = 12.dp, bottom = 87.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val heartTint by animateColorAsState(if (isLiked) LikePink else Color.White, FrostMotion.fade())
                FrostPress(toggle, Modifier.size(48.dp), description = stringResource(Res.string.like), glass = false, shape = CircleShape) {
                    Icon(vectorResource(if (isLiked) Res.drawable.ic_favorite_fill else Res.drawable.ic_favorite),
                        null, tint = heartTint, modifier = Modifier.size(30.dp).graphicsLayer {
                            scaleX = sideScale.value; scaleY = sideScale.value
                        })
                }
                if (article.source.isWiki) FrostPress(onOpenDiscussion, Modifier.size(48.dp), description = stringResource(Res.string.discussion), glass = false, shape = CircleShape) {
                    Icon(vectorResource(Res.drawable.ic_discussion), null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                FrostPress({ share.share(article.url) }, Modifier.size(48.dp), description = stringResource(Res.string.share), glass = false, shape = CircleShape) {
                    Icon(vectorResource(Res.drawable.ic_share), null, tint = Color.White, modifier = Modifier.size(29.dp))
                }
            }
        if (burstVisible) {
            Box(Modifier.align(Alignment.Center).size(132.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val t = burstProgress.value
                    val particleProgress = ((t - .14f) / .65f).coerceIn(0f, 1f)
                    val opacity = (1f - particleProgress) * (t / .18f).coerceIn(0f, 1f) * .64f
                    repeat(4) { index ->
                        val angle = (index * 90f + 45f) * kotlin.math.PI / 180.0
                        val radius = (23.dp.toPx() + 29.dp.toPx() * particleProgress)
                        drawCircle(
                            color = if (index % 2 == 0) LikePink else Color(0xFFFFB0BF),
                            radius = 2.4.dp.toPx() * (1f - .6f * particleProgress),
                            center = center + Offset(
                                (kotlin.math.cos(angle) * radius).toFloat(),
                                (kotlin.math.sin(angle) * radius).toFloat()
                            ),
                            alpha = opacity
                        )
                    }
                }
                Icon(vectorResource(Res.drawable.ic_favorite_fill), null, tint = LikePink,
                    modifier = Modifier.align(Alignment.Center).size(82.dp).graphicsLayer {
                        val t = burstProgress.value
                        val s = when {
                            t < .23f -> .66f + .46f * FrostMotion.easing.transform(t / .23f)
                            t < .48f -> 1.12f - .12f * FrostMotion.easing.transform((t - .23f) / .25f)
                            else -> 1f - .10f * ((t - .48f) / .52f)
                        }
                        scaleX = s; scaleY = s
                        alpha = minOf((t / .12f).coerceIn(0f, 1f), ((1f - t) / .28f).coerceIn(0f, 1f))
                    })
            }
        }
    }
}

/** Full-bleed artwork melts into the sampled top and bottom surface. */
private fun Modifier.matteSeam(tone: ArtworkTone): Modifier = drawWithCache {
    val overlay = Brush.verticalGradient(
        0f to tone.top,
        .035f to tone.top.copy(alpha = .83f),
        .09f to tone.top.copy(alpha = .32f),
        .17f to Color.Transparent,
        .64f to Color.Transparent,
        .76f to tone.bottom.copy(alpha = .12f),
        .88f to tone.bottom.copy(alpha = .56f),
        .96f to tone.bottom.copy(alpha = .93f),
        1f to tone.bottom
    )
    onDrawWithContent { drawContent(); drawRect(overlay) }
}
