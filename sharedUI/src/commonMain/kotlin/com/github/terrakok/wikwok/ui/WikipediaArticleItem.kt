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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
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
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.PlatformContext
import com.github.terrakok.wikwok.wikipediaService
import kotlinx.coroutines.CancellationException
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.github.terrakok.wikwok.LocalImageLoader
import com.github.terrakok.wikwok.LocalShareService
import com.github.terrakok.wikwok.data.WikipediaArticle
import dev.chrisbanes.haze.*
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

@OptIn(ExperimentalHazeApi::class)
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
    val state = rememberHazeState()
    var imageUrl by remember(article.url) { mutableStateOf(article.thumbnail) }
    var imageFailed by remember(article.url) { mutableStateOf(false) }
    var imageAttempt by remember(article.url) { mutableIntStateOf(0) }
    val cover = remember(context, imageUrl) { imageUrl?.let { feedImageRequest(context, it) } }
    val ambient = remember(context, imageUrl) { ImageRequest.Builder(context).data(imageUrl).size(64).build() }
    LaunchedEffect(imageFailed, imageAttempt) {
        if (imageFailed && imageAttempt < 2) {
            delay(if (imageAttempt == 0) 700L else 1200L)
            if (imageAttempt == 1) {
                try { wikipediaService.getImageFallback(article)?.let { imageUrl = it } }
                catch (e: CancellationException) { throw e } catch (_: Exception) {}
            }
            imageFailed = false
            imageAttempt++
        }
    }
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
        val previewLines = if (compact) 3 else 4
        val immersive = isImmersiveCover(article.thumbnailWidth, article.thumbnailHeight, maxWidth.value / maxHeight.value.coerceAtLeast(1f))
        val captionHeight = (maxHeight * .54f).coerceIn(220.dp, 440.dp)
        val artworkHeight = (maxHeight * if (compact) .43f else .49f).coerceAtLeast(150.dp)
        val artworkWidth = (maxWidth - 40.dp).coerceAtLeast(1.dp)
        val imageAspect = if ((article.thumbnailWidth ?: 0) > 0 && (article.thumbnailHeight ?: 0) > 0)
            article.thumbnailWidth!!.toFloat() / article.thumbnailHeight!! else null
        Box(Modifier.fillMaxSize().hazeSource(state).pointerInput(article.url) {
            detectTapGestures(onDoubleTap = {
                if (!currentLike) toggle() else pulse++
                burst++
            })
        }) {
            if (immersive) {
                key(imageAttempt) { AsyncImage(model = cover, contentDescription = article.title, imageLoader = loader,
                    onError = { imageFailed = true }, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            } else {
                AsyncImage(model = ambient, contentDescription = null, imageLoader = loader,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(100.dp))
                Box(Modifier.fillMaxSize().background(Color(0xFF17191D).copy(alpha = .48f)))
                Box(Modifier.align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(top = 58.dp, start = 20.dp, end = 20.dp)
                    .fillMaxWidth().height(artworkHeight),
                    contentAlignment = Alignment.Center) {
                    var decodedAspect by remember(article.url) { mutableStateOf<Float?>(null) }
                    val aspect = imageAspect ?: decodedAspect ?: 1f
                    val fittedWidth = minOf(artworkWidth, artworkHeight * aspect).coerceAtLeast(1.dp)
                    val fittedHeight = minOf(artworkHeight, artworkWidth / aspect).coerceAtLeast(1.dp)
                    key(imageAttempt) { AsyncImage(model = cover, contentDescription = article.title, imageLoader = loader,
                        onError = { imageFailed = true }, onSuccess = { result ->
                            val size = result.painter.intrinsicSize
                            if (size.width.isFinite() && size.height.isFinite() && size.width > 0f && size.height > 0f)
                                decodedAspect = size.width / size.height
                        },
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(fittedWidth, fittedHeight).featherArtwork()) }
                }
            }
        }
        // Real, spatially aligned backdrop blur. The mask hides the top edge of the effect.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(captionHeight)
            .hazeEffect(state, style = HazeStyle(
                backgroundColor = FeedBlack,
                tint = HazeTint(Color.Black.copy(alpha = .22f)),
                blurRadius = 52.dp, noiseFactor = .018f
            )) {
                inputScale = HazeInputScale.Fixed(.5f)
                mask = Brush.verticalGradient(0f to Color.Transparent, .32f to Color.Black.copy(alpha = .32f), .8f to Color.Black)
            })
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = .50f),
            .20f to Color.Transparent,
            .42f to Color.Transparent,
            .68f to Color.Black.copy(alpha = .45f),
            .88f to Color.Black.copy(alpha = .72f),
            1f to FeedBlack.copy(alpha = .96f)
        )))
        Row(Modifier.align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(start = 20.dp, end = 72.dp, bottom = 76.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("W", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        style = LocalTextStyle.current.copy(shadow = CaptionShadow))
                    Text("Wikipedia", color = Color.White.copy(alpha = .84f), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        style = LocalTextStyle.current.copy(shadow = CaptionShadow))
                    Text("·  " + article.language.code.uppercase(), color = Color.White.copy(alpha = .65f), fontSize = 11.sp)
                }
                Text(article.title, color = Color.White, fontSize = if (compact) 23.sp else 26.sp,
                    lineHeight = if (compact) 27.sp else 30.sp, fontWeight = FontWeight.Bold, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, style = LocalTextStyle.current.copy(shadow = CaptionShadow,
                        textDirection = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
                Text(article.extract, color = Color.White.copy(alpha = .90f), fontSize = 15.sp, lineHeight = 21.sp,
                    maxLines = previewLines, overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(shadow = CaptionShadow,
                        textDirection = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr))
                FrostPress(onOpenArticle, Modifier.heightIn(min = 44.dp), glass = false, shape = RoundedCornerShape(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(stringResource(Res.string.read_more), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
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
                FrostPress(onOpenDiscussion, Modifier.size(48.dp), description = stringResource(Res.string.discussion), glass = false, shape = CircleShape) {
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

/** Fade the edges of the displayed image into its low-frequency backdrop. */
private fun Modifier.featherArtwork(): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithContent {
    drawContent()
    val x = minOf(24.dp.toPx(), size.width * .12f) / size.width.coerceAtLeast(1f)
    val y = minOf(24.dp.toPx(), size.height * .12f) / size.height.coerceAtLeast(1f)
    drawRect(brush = Brush.horizontalGradient(0f to Color.Transparent, x to Color.Black,
        1f - x to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    drawRect(brush = Brush.verticalGradient(0f to Color.Transparent, y to Color.Black,
        1f - y to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

internal fun feedImageRequest(context: PlatformContext, url: String): ImageRequest =
    ImageRequest.Builder(context).data(url).size(900).crossfade(180).build()
