package com.github.terrakok.wikwok.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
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
import com.github.terrakok.wikwok.LocalImageLoader
import com.github.terrakok.wikwok.LocalShareService
import com.github.terrakok.wikwok.data.WikipediaArticle
import com.github.terrakok.wikwok.wikipediaService
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import wikwok.composeapp.generated.resources.*

private data class ReaderBlock(val text: String, val heading: Boolean = false)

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
    var fullText by remember(article.url) { mutableStateOf<String?>(null) }
    var loading by remember(article.url) { mutableStateOf(true) }
    var failed by remember(article.url) { mutableStateOf(false) }
    val blocks = remember(fullText, article.extract) { articleBlocks(fullText ?: article.extract) }
    val share = LocalShareService.current
    val uri = LocalUriHandler.current
    val rtl = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr

    LaunchedEffect(article.url, attempt) {
        loading = true
        failed = false
        try {
            fullText = wikipediaService.getFullArticle(article)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().background(FeedBlack)
        .windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(vectorResource(Res.drawable.ic_arrow_back), stringResource(Res.string.back), tint = Color.White)
            }
            Text(stringResource(Res.string.reader), modifier = Modifier.weight(1f), color = Color.White,
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { share.share(article.url) }) {
                Icon(vectorResource(Res.drawable.ic_share), stringResource(Res.string.share), tint = Color.White)
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = .10f))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (article.thumbnail != null) {
                item {
                    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
                        AsyncImage(model = article.thumbnail, contentDescription = article.title,
                            imageLoader = LocalImageLoader.current, contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp))
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Wikipedia · " + article.language.code.uppercase(), color = Color.White.copy(alpha = .66f), fontSize = 13.sp)
                    Text(article.title, color = Color.White, fontSize = 32.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold,
                        style = LocalTextStyle.current.copy(textDirection = rtl))
                    if (loading) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(stringResource(Res.string.loading_full), color = Color.White.copy(alpha = .7f), fontSize = 13.sp)
                    }
                    if (failed) {
                        Text(stringResource(Res.string.reader_error), color = Color.White.copy(alpha = .8f))
                        OutlinedButton(onClick = { attempt++ }) { Text(stringResource(Res.string.retry)) }
                    }
                }
            }
            items(blocks) { block ->
                Text(block.text, color = if (block.heading) Color.White else Color(0xFFDFDFE4),
                    fontSize = if (block.heading) 23.sp else 17.sp,
                    lineHeight = if (block.heading) 29.sp else 27.sp,
                    fontWeight = if (block.heading) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.fillMaxWidth().padding(top = if (block.heading) 12.dp else 0.dp),
                    style = LocalTextStyle.current.copy(textDirection = rtl))
            }
            item {
                HorizontalDivider(color = Color.White.copy(alpha = .10f))
                Spacer(Modifier.height(12.dp))
                Text(stringResource(Res.string.source_note), color = Color.White.copy(alpha = .64f), fontSize = 12.sp, lineHeight = 17.sp)
                TextButton(onClick = { uri.openUri(article.url) }) { Text(stringResource(Res.string.open_source)) }
            }
        }
    }
}
