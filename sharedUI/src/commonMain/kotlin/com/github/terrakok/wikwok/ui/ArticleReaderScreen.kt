package com.github.terrakok.wikwok.ui

import androidx.compose.animation.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import com.github.terrakok.wikwok.LocalImageLoader
import com.github.terrakok.wikwok.LocalShareService
import com.github.terrakok.wikwok.data.WikipediaArticle
import com.github.terrakok.wikwok.wikipediaService
import com.github.terrakok.wikwok.discoveryHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlin.time.TimeSource
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import com.github.terrakok.wikwok.data.SectionDigest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import wikwok.composeapp.generated.resources.*

private data class ReaderBlock(val text: String, val heading: Boolean = false)

private fun coverageBlocks(text: String, title: String): List<ReaderBlock> = SectionDigest.summarize(text, title).flatMap { section ->
    listOfNotNull(section.title?.let { ReaderBlock(it, true) }) +
        section.paragraphs.map { ReaderBlock(it) }
}

private fun articleBlocks(text: String): List<ReaderBlock> {
    val result = mutableListOf<ReaderBlock>()
    val paragraph = mutableListOf<String>()
    val heading = Regex("^={2,6}\\s*(.*?)\\s*={2,6}$")
    fun flush() {
        if (paragraph.isNotEmpty()) {
            result.add(ReaderBlock(paragraph.joinToString("\n")))
            paragraph.clear()
        }
    }
    text.lineSequence().forEach { raw ->
        val line = raw.trim()
        val title = heading.matchEntire(line)?.groupValues?.get(1)
        when {
            title != null -> { flush(); result.add(ReaderBlock(title, true)) }
            line.isBlank() -> flush()
            else -> paragraph.add(line)
        }
    }
    flush()
    return result
}

@Composable
internal fun ArticleReaderScreen(article: WikipediaArticle, onBack: () -> Unit) {
    var attempt by remember(article.url) { mutableIntStateOf(0) }
    var fullBlocks by remember(article.url) { mutableStateOf<List<ReaderBlock>?>(null) }
    var digestBlocks by remember(article.url) { mutableStateOf<List<ReaderBlock>?>(null) }
    var original by rememberSaveable(article.url) { mutableStateOf(article.source.isRss) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var loading by remember(article.url) { mutableStateOf(true) }
    var failed by remember(article.url) { mutableStateOf(false) }
    val previewBlocks = remember(article.extract) { articleBlocks(article.extract) }
    val previewDigest = remember(article.extract, article.title, article.source) { if (article.source.isRss) articleBlocks(article.extract) else coverageBlocks(article.extract, article.title) }
    val blocks = if (original) fullBlocks ?: previewBlocks else digestBlocks ?: previewDigest
    val share = LocalShareService.current
    val uri = LocalUriHandler.current
    val rtl = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr

    LaunchedEffect(article.url) { discoveryHistory.record(article, true) }
    LaunchedEffect(article.url, attempt) {
        loading = true
        failed = false
        try {
            val started = TimeSource.Monotonic.markNow()
            // The request runs during the transition. Only publication of the
            // parsed result is deferred, not the request itself.
            val result = wikipediaService.getFullArticle(article)
            val parsed = withContext(Dispatchers.Default) {
                articleBlocks(result) to if (article.source.isRss) articleBlocks(result) else coverageBlocks(result, article.title)
            }
            if (attempt == 0) {
                val remaining = FrostMotion.ReaderOpenMillis.toLong() + 40L - started.elapsedNow().inWholeMilliseconds
                if (remaining > 0) delay(remaining)
            }
            fullBlocks = parsed.first
            digestBlocks = parsed.second
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    val readerHaze = rememberHazeState()
    Box(Modifier.fillMaxSize().background(FeedBlack)
        .windowInsetsPadding(WindowInsets.safeDrawing)) {
        LazyColumn(Modifier.fillMaxSize().hazeSource(readerHaze),
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp, top = 78.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (article.thumbnail != null) {
                item(key = "cover") {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF171A20))) {
                        AsyncImage(model = feedImageRequest(LocalPlatformContext.current, article.thumbnail), contentDescription = article.title,
                            imageLoader = LocalImageLoader.current, contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(246.dp))
                    }
                }
            }
            item(key = "title") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(article.source.labelFor(article.language) + " · " + article.language.code.uppercase(), color = Color.White.copy(alpha = .66f), fontSize = 13.sp)
                    Text(article.title, color = Color.White, fontSize = 31.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold,
                        style = LocalTextStyle.current.copy(textDirection = rtl))
                    if (article.source.isRss) {
                        val status = when {
                            loading -> if (article.language.code == "ru") "Загружаем текст статьи…" else "Loading article…"
                            fullBlocks != null -> if (article.language.code == "ru") "Текст издания · режим чтения" else "Publisher text · reading mode"
                            else -> if (article.language.code == "ru") "Анонс: текст недоступен" else "Preview: article text unavailable"
                        }
                        Text(status, color = Color.White.copy(alpha = .66f), fontSize = 14.sp)
                    } else Row(Modifier.fillMaxWidth().frost(RoundedCornerShape(20.dp), strong = true).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FrostPress({ if (original) { original = false; scope.launch { listState.scrollToItem(0) } } }, Modifier.weight(1f).height(42.dp), selected = !original, glass = !original) {
                            Text(stringResource(Res.string.digest), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                        FrostPress({ if (!original) { original = true; scope.launch { listState.scrollToItem(0) } } }, Modifier.weight(1f).height(42.dp), selected = original, glass = original) {
                            Text(stringResource(Res.string.original_text), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (!article.source.isRss && !original && blocks.isNotEmpty()) Text(stringResource(Res.string.digest_note), color = Color.White.copy(alpha = .55f), fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
            if (!original && blocks.isEmpty() && !loading) item(key = "digest-unavailable") {
                Text(stringResource(Res.string.digest_unavailable), color = Color.White.copy(alpha = .8f), fontSize = 15.sp)
                FrostButton(stringResource(Res.string.original_text), { original = true }, Modifier.fillMaxWidth())
            }
            itemsIndexed(blocks, key = { index, _ -> "${if (original) "original" else "digest"}-$index" }) { index, block ->
                if (!original && !block.heading) {
                    Text(block.text, color = Color(0xFFEEEEF0), fontSize = 16.sp, lineHeight = 24.sp,
                        modifier = Modifier.fillMaxWidth(),
                        style = LocalTextStyle.current.copy(textDirection = rtl))
                } else Text(block.text, color = if (block.heading) Color.White else Color(0xFFDFDFE4),
                    fontSize = if (block.heading) 23.sp else 17.sp,
                    lineHeight = if (block.heading) 29.sp else 27.sp,
                    fontWeight = if (block.heading) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.fillMaxWidth().padding(top = if (block.heading) 12.dp else 0.dp),
                    style = LocalTextStyle.current.copy(textDirection = rtl))
            }
            item(key = "reader-footer") {
                if (loading) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        FrostLoading()
                        Text(stringResource(Res.string.loading_full), color = Color.White.copy(alpha = .7f), fontSize = 13.sp)
                    }
                }
                if (failed) {
                    Text(stringResource(Res.string.reader_error), color = Color.White.copy(alpha = .8f))
                    FrostButton(stringResource(Res.string.retry), { attempt++ })
                    if (article.source.isRss) {
                        Spacer(Modifier.height(8.dp))
                        FrostButton(if (article.language.code == "ru") "Открыть оригинал на сайте" else "Open publisher page", { uri.openUri(article.url) }, Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(12.dp))
                }
                HorizontalDivider(color = Color.White.copy(alpha = .10f))
                Spacer(Modifier.height(12.dp))
                Text(if (article.source.isRss) article.source.labelFor(article.language) + (if (article.language.code == "ru") " · Оригинал публикации" else " · Original publication")
                    else article.attribution ?: article.source.labelFor(article.language) + " · CC BY-SA", color = Color.White.copy(alpha = .64f), fontSize = 12.sp, lineHeight = 17.sp,
                    modifier = Modifier.clickable { uri.openUri(article.url) })
                Spacer(Modifier.height(10.dp))

            }
        }
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().backdropGlass(readerHaze, RoundedCornerShape(0.dp)).padding(horizontal = 14.dp, vertical = 8.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            FrostPress(onBack, Modifier.size(44.dp), description = stringResource(Res.string.back), glass = false) {
                Icon(vectorResource(Res.drawable.ic_arrow_back), stringResource(Res.string.back), tint = Color.White)
            }
            Text(stringResource(Res.string.reader), modifier = Modifier.weight(1f).padding(horizontal = 14.dp), color = Color.White,
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Box(Modifier.width(34.dp), contentAlignment = Alignment.Center) {
                androidx.compose.animation.AnimatedVisibility(loading, enter = fadeIn(FrostMotion.fade()), exit = fadeOut(FrostMotion.fade())) { FrostLoading() }
            }
            FrostPress({ share.share(article.url) }, Modifier.size(44.dp), description = stringResource(Res.string.share), glass = false) {
                Icon(vectorResource(Res.drawable.ic_share), stringResource(Res.string.share), tint = Color.White)
            }
        }

    }
}
