package com.github.terrakok.wikwok.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.terrakok.wikwok.data.DiscussionPage
import com.github.terrakok.wikwok.data.WikipediaArticle
import com.github.terrakok.wikwok.wikipediaService
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import wikwok.composeapp.generated.resources.*

@Composable
internal fun DiscussionScreen(article: WikipediaArticle, onBack: () -> Unit) {
    var page by remember(article.url) { mutableStateOf<DiscussionPage?>(null) }
    var failed by remember(article.url) { mutableStateOf(false) }
    var attempt by remember(article.url) { mutableIntStateOf(0) }
    val haze = rememberHazeState()
    val uri = LocalUriHandler.current
    val direction = if (article.language.isRtl) TextDirection.Rtl else TextDirection.Ltr
    LaunchedEffect(article.url, attempt) {
        failed = false
        try {
            page = wikipediaService.getDiscussion(article)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    Box(Modifier.fillMaxSize().background(FeedBlack).windowInsetsPadding(WindowInsets.safeDrawing)) {
        LazyColumn(Modifier.fillMaxSize().hazeSource(haze),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 78.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "title") {
                Text(article.title, color = Color.White, fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(Res.string.discussion_hint), color = Color.White.copy(alpha = .6f), fontSize = 13.sp, lineHeight = 19.sp)
            }
            val current = page
            when {
                failed -> item {
                    Text(stringResource(Res.string.discussion_error), color = Color.White.copy(alpha = .8f))
                    Spacer(Modifier.height(12.dp))
                    FrostButton(stringResource(Res.string.retry), { attempt++ })
                }
                current == null -> item {
                    Row(Modifier.padding(vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        FrostLoading()
                        Text(stringResource(Res.string.loading), color = Color.White.copy(alpha = .75f))
                    }
                }
                current.blocks.isEmpty() -> item {
                    Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(vectorResource(Res.drawable.ic_discussion), null, tint = Color.White.copy(alpha = .7f), modifier = Modifier.size(32.dp))
                        Text(stringResource(Res.string.discussion_empty), color = Color.White.copy(alpha = .8f), fontSize = 16.sp)
                    }
                }
                else -> itemsIndexed(current.blocks, key = { i, _ -> i }) { _, block ->
                    Text(block.text, modifier = Modifier.fillMaxWidth().padding(start = (block.indent * 12).dp, top = if (block.heading) 14.dp else 0.dp),
                        color = if (block.heading) Color.White else Color(0xFFDDDEE2),
                        fontSize = if (block.heading) 21.sp else 15.sp,
                        lineHeight = if (block.heading) 26.sp else 23.sp,
                        fontWeight = if (block.heading) FontWeight.SemiBold else FontWeight.Normal,
                        style = LocalTextStyle.current.copy(textDirection = direction))
                }
            }

            if (current != null && current.blocks.isNotEmpty()) item(key = "attribution") {
                Spacer(Modifier.height(12.dp))
                Text(article.source.labelFor(article.language) + " · CC BY-SA", color = Color.White.copy(alpha = .55f), fontSize = 12.sp,
                    lineHeight = 17.sp, modifier = Modifier.clickable { uri.openUri(current.url) })
            }
        }
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().backdropGlass(haze, RoundedCornerShape(0.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            FrostPress(onBack, Modifier.size(44.dp), description = stringResource(Res.string.back), glass = false) {
                Icon(vectorResource(Res.drawable.ic_arrow_back), null, tint = Color.White)
            }
            Text(stringResource(Res.string.discussion), modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
