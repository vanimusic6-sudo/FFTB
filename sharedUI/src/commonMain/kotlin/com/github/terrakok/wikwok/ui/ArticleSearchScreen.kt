package com.github.terrakok.wikwok.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import com.github.terrakok.wikwok.LocalImageLoader
import com.github.terrakok.wikwok.data.*
import com.github.terrakok.wikwok.wikipediaService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import wikwok.composeapp.generated.resources.*

internal data class SearchState(
    val query: String = "", val items: List<WikipediaArticle> = emptyList(),
    val next: Int? = null, val loading: Boolean = false, val failed: Boolean = false
)
internal class ArticleSearchViewModel(private val language: Language) : ViewModel() {
    private val _state = MutableStateFlow(SearchState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    fun change(text: String) {
        if (text == _state.value.query) return
        job?.cancel()
        _state.value = SearchState(query = text, loading = text.trim().length >= 2)
        if (text.trim().length >= 2) request(text, null, true)
    }
    fun more() {
        val s = _state.value
        if (!s.loading && s.next != null) request(s.query, s.next, false)
    }
    fun retry() {
        val s = _state.value
        if (!s.loading && s.query.trim().length >= 2) request(s.query, if (s.items.isEmpty()) null else s.next, false)
    }
    private fun request(text: String, offset: Int?, debounce: Boolean) {
        job?.cancel()
        _state.update { it.copy(loading = true, failed = false) }
        job = viewModelScope.launch {
            try {
                if (debounce) delay(380)
                val page = wikipediaService.searchArticles(text, language, offset ?: 0)
                if (_state.value.query == text) _state.update {
                    it.copy(items = ((if (offset == null) emptyList() else it.items) + page.articles).distinctBy { a -> a.identity },
                        next = page.nextOffset, loading = false, failed = false)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (_state.value.query == text) _state.update { it.copy(loading = false, failed = true) }
            }
        }
    }
}

@Composable
internal fun ArticleSearchScreen(languageCode: String, onBack: () -> Unit, onOpen: (WikipediaArticle) -> Unit) {
    val language = popularLanguages.firstOrNull { it.code == languageCode } ?: EnglishLanguage
    val vm = viewModel { ArticleSearchViewModel(language) }
    val state by vm.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    val loader = LocalImageLoader.current
    val context = LocalPlatformContext.current
    LaunchedEffect(state.query) { list.scrollToItem(0) }
    Column(Modifier.fillMaxSize().background(FeedBlack).windowInsetsPadding(WindowInsets.safeDrawing)
        .imePadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FrostPress(onBack, Modifier.size(44.dp), description = stringResource(Res.string.back), glass = false) {
                Icon(vectorResource(Res.drawable.ic_arrow_back), null, tint = Color.White)
            }
            Text(stringResource(Res.string.search_articles), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            Text(language.code.uppercase(), color = Color.White.copy(alpha = .6f), fontSize = 13.sp)
        }
        BasicTextField(value = state.query, onValueChange = vm::change, singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth().frost(RoundedCornerShape(22.dp), strong = true),
            decorationBox = { field ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(52.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(vectorResource(Res.drawable.ic_search), null, tint = Color.White.copy(alpha = .6f), modifier = Modifier.size(20.dp))
                    Box(Modifier.weight(1f)) {
                        if (state.query.isEmpty()) Text(stringResource(Res.string.search_hint), color = Color.White.copy(alpha = .45f), fontSize = 16.sp)
                        field()
                    }
                    if (state.query.isNotEmpty()) FrostPress({ vm.change("") }, Modifier.size(36.dp), glass = false,
                        description = stringResource(Res.string.search_clear)) { Text("×", color = Color.White, fontSize = 24.sp) }
                }
            })
        Spacer(Modifier.height(12.dp))
        LazyColumn(state = list, modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (state.query.trim().length < 2) item {
                Text(stringResource(Res.string.search_prompt), color = Color.White.copy(alpha = .65f), fontSize = 15.sp,
                    modifier = Modifier.padding(12.dp))
            }
            items(state.items, key = { it.identity }) { article ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
                    focus.clearFocus(); onOpen(article)
                }.padding(vertical = 10.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    Box(Modifier.size(76.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF22252A)), contentAlignment = Alignment.Center) {
                        if (article.thumbnail != null) AsyncImage(model = feedImageRequest(context, article.thumbnail),
                            contentDescription = null, imageLoader = loader, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Icon(vectorResource(Res.drawable.ic_reader), null, tint = Color.White.copy(alpha = .5f))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(article.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (article.extract.isNotBlank()) Text(article.extract, color = Color.White.copy(alpha = .65f),
                            fontSize = 13.sp, lineHeight = 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(vectorResource(Res.drawable.ic_arrow_right), null, tint = Color.White.copy(alpha = .5f), modifier = Modifier.size(17.dp))
                }
            }
            if (state.loading) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { FrostLoading() } }
            else if (state.failed) item { FrostButton(stringResource(Res.string.retry), vm::retry, Modifier.fillMaxWidth()) }
            else if (state.query.trim().length >= 2 && state.items.isEmpty()) item {
                Text(stringResource(Res.string.search_empty), color = Color.White.copy(alpha = .65f), modifier = Modifier.padding(12.dp))
            }
            else if (state.next != null) item { FrostButton(stringResource(Res.string.search_more), vm::more, Modifier.fillMaxWidth()) }
        }
    }
}
