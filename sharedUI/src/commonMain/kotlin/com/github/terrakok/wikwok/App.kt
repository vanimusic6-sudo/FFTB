package com.github.terrakok.wikwok

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import com.github.terrakok.wikwok.ui.FrostMotion
import com.github.terrakok.wikwok.ui.FrostPress
import com.github.terrakok.wikwok.ui.frost
import com.github.terrakok.wikwok.ui.backdropGlass
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.github.terrakok.wikwok.ui.ArticleReaderScreen
import com.github.terrakok.wikwok.ui.DiscussionScreen
import com.github.terrakok.wikwok.data.WikipediaArticle
import wikwok.composeapp.generated.resources.*
import wikwok.composeapp.generated.resources.ic_family_star
import wikwok.composeapp.generated.resources.ic_favorite_fill
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.*
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.loggerConfigInit
import co.touchlab.kermit.platformLogWriter
import coil3.ImageLoader
import coil3.compose.LocalPlatformContext
import com.github.terrakok.wikwok.data.LikedArticles
import com.github.terrakok.wikwok.data.LikedArticlesStore
import com.github.terrakok.wikwok.data.ShareService
import com.github.terrakok.wikwok.data.WikipediaService
import com.github.terrakok.wikwok.theme.AppTheme
import com.github.terrakok.wikwok.ui.LikedArticlesScreen
import com.github.terrakok.wikwok.ui.WikipediaScreen
import com.github.terrakok.wikwok.ui.StudyScreen
import com.github.terrakok.wikwok.ui.ArticleSearchScreen
import com.russhwolf.settings.Settings
import io.github.xxfast.kstore.KStore
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import wikwok.composeapp.generated.resources.Res
import wikwok.composeapp.generated.resources.app_name
import wikwok.composeapp.generated.resources.ic_arrow_back
import wikwok.composeapp.generated.resources.text_copied

internal val Log = Logger(
    config = loggerConfigInit(
        platformLogWriter(),
        minSeverity = Severity.Info
    ),
    tag = "FFTB"
)

internal val LocalImageLoader = compositionLocalOf<ImageLoader> { error("ImageLoader not provided") }
internal val LocalShareService = compositionLocalOf<ShareService> { error("ShareService not provided") }
internal val wikipediaService = WikipediaService()
internal val likedArticlesStore = LikedArticlesStore(createStore("liked_articles_store"))
internal val settings = Settings()

internal expect fun createStore(name: String): KStore<LikedArticles>
internal expect fun clipEntryOf(text: String): ClipEntry

@Composable
fun App(
    shareService: ShareService? = null,
    onThemeChanged: @Composable (isDark: Boolean) -> Unit = {}
) = AppTheme(onThemeChanged) {
    val context = LocalPlatformContext.current
    val imageLoader = remember(context) { ImageLoader(context) }
    val coroutineScope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val snackbarHostState = remember { SnackbarHostState() }

    val share = shareService ?: object : ShareService {
        override fun share(text: String) {
            coroutineScope.launch {
                clipboard.setClipEntry(clipEntryOf(text))
                snackbarHostState.showSnackbar(getString(Res.string.text_copied))
            }
        }
    }

    CompositionLocalProvider(
        LocalImageLoader provides imageLoader,
        LocalShareService provides share,
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) { data ->
                Box(Modifier.padding(16.dp).frost(RoundedCornerShape(22.dp), strong = true).padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Text(data.visuals.message, color = Color.White, fontSize = 14.sp)
                }
            } }
        ) {
            val backStack = rememberNavBackStack(navSerializationConfig, MainDestination)
            BrowserNavigation(backStack)
            NavDisplay(
                modifier = Modifier.fillMaxSize(),
                backStack = backStack,
                // The reader is a modal-depth destination, not a tab. Keep the hub
                // opaque underneath throughout both forward and reverse transitions.
                transitionSpec = {
                    (slideInVertically(animationSpec = FrostMotion.readerOpen()) { it / 3 } +
                        fadeIn(animationSpec = FrostMotion.readerReveal(), initialAlpha = .72f)) togetherWith
                        ExitTransition.KeepUntilTransitionsFinished
                },
                popTransitionSpec = {
                    EnterTransition.None togetherWith (slideOutVertically(animationSpec = FrostMotion.readerClose()) { it / 3 } +
                        fadeOut(animationSpec = FrostMotion.readerClose(), targetAlpha = 0f))
                },
                predictivePopTransitionSpec = {
                    EnterTransition.None togetherWith (slideOutVertically(animationSpec = FrostMotion.readerClose()) { it / 3 } +
                        fadeOut(animationSpec = FrostMotion.readerClose(), targetAlpha = 0f))
                },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator()
                ),
                entryProvider = entryProvider {
                    entry<MainDestination> {
                        FeedHub(
                            active = backStack.lastOrNull() == MainDestination,
                            onOpenArticle = { article ->
                                if (backStack.lastOrNull() == MainDestination) backStack.add(ArticleDestination(article))
                            },
                            onOpenDiscussion = { article ->
                                if (backStack.lastOrNull() == MainDestination) backStack.add(DiscussionDestination(article))
                            },
                            onSearch = { code ->
                                if (backStack.lastOrNull() == MainDestination) backStack.add(SearchDestination(code))
                            }
                        )
                    }
                    // Retain the old destination key so restored stacks and browser links
                    // from older versions continue to open instead of failing to deserialize.
                    entry<LikedArticlesDestination> {
                        FeedHub(
                            initiallySaved = true,
                            active = backStack.lastOrNull() == LikedArticlesDestination,
                            onOpenArticle = { article ->
                                if (backStack.lastOrNull() == LikedArticlesDestination) backStack.add(ArticleDestination(article))
                            },
                            onOpenDiscussion = { article ->
                                if (backStack.lastOrNull() == LikedArticlesDestination) backStack.add(DiscussionDestination(article))
                            },
                            onSearch = { code ->
                                if (backStack.lastOrNull() == LikedArticlesDestination) backStack.add(SearchDestination(code))
                            }
                        )
                    }
                    entry<SearchDestination> { destination ->
                        ArticleSearchScreen(destination.languageCode, onBack = {
                            if (backStack.lastOrNull() == destination) backStack.removeLastOrNull()
                        }, onOpen = { article ->
                            if (backStack.lastOrNull() == destination) backStack.add(ArticleDestination(article))
                        })
                    }
                    entry<DiscussionDestination> { destination ->
                        DiscussionScreen(destination.article, onBack = {
                            if (backStack.lastOrNull() == destination) backStack.removeLastOrNull()
                        })
                    }
                    entry<ArticleDestination> { destination ->
                        ArticleReaderScreen(destination.article, onBack = {
                            if (backStack.lastOrNull() == destination) backStack.removeLastOrNull()
                        })
                    }
                }
            )
        }
    }
}

@Composable
private fun FeedHub(
    active: Boolean,
    onOpenArticle: (WikipediaArticle) -> Unit,
    onOpenDiscussion: (WikipediaArticle) -> Unit,
    onSearch: (String) -> Unit,
    initiallySaved: Boolean = false
) {
    var tab by rememberSaveable { mutableIntStateOf(if (initiallySaved) 2 else 0) }
    val stateHolder = rememberSaveableStateHolder()
    val chromeHaze = rememberHazeState()
    val tabBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = tabBackState,
        isBackEnabled = active && tab != 0,
        onBackCompleted = { tab = 0 }
    )

    Box(Modifier.fillMaxSize().background(Color(0xFF0A0B0D))) {
        // Tabs are equal-depth views. Never move or fade the whole navigation shell.
        // SaveableStateProvider keeps each pager position; the view models belong to
        // this root entry, so switching tabs does not recreate the feed or refetch it.
        AnimatedContent(
            targetState = tab,
            modifier = Modifier.fillMaxSize().hazeSource(chromeHaze),
            transitionSpec = {
                (fadeIn(FrostMotion.tab()) togetherWith ExitTransition.KeepUntilTransitionsFinished)
                    .apply { targetContentZIndex = 1f }
                    .using(null)
            },
            label = "feed-tabs"
        ) { selectedTab ->
            stateHolder.SaveableStateProvider(selectedTab) {
                Box(Modifier.fillMaxSize().background(Color(0xFF0A0B0D))) {
                    when (selectedTab) {
                        2 -> LikedArticlesScreen(onOpenArticle = { if (active && tab == 2) onOpenArticle(it) },
                            onOpenDiscussion = { if (active && tab == 2) onOpenDiscussion(it) })
                        1 -> StudyScreen()
                        else -> WikipediaScreen(active = active && tab == 0, onSearch = { if (active && tab == 0) onSearch(it) },
                            onOpenArticle = { if (active && tab == 0) onOpenArticle(it) },
                            onOpenDiscussion = { if (active && tab == 0) onOpenDiscussion(it) })
                    }
                }
            }
        }

        Row(
            Modifier.align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("fftb", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.8).sp)
            Spacer(Modifier.width(12.dp))
            // Fixed header position; only the label changes, not its surrounding layout.
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn(FrostMotion.tab()) togetherWith fadeOut(FrostMotion.tab()) },
                label = "tab-title"
            ) { selectedTab ->
                Text(stringResource(when (selectedTab) { 1 -> Res.string.study; 2 -> Res.string.saved; else -> Res.string.discover }),
                    color = Color.White.copy(alpha = .9f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 22.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(Modifier.widthIn(max = 338.dp).fillMaxWidth()
                .backdropGlass(chromeHaze, RoundedCornerShape(28.dp)).padding(4.dp)) {
                val tabWidth = maxWidth / 3
                val indicator = androidx.compose.animation.core.animateFloatAsState(
                    tab.toFloat(), FrostMotion.indicator(), label = "tab-indicator"
                )
                Box(Modifier.width(tabWidth).height(48.dp)
                    .graphicsLayer { translationX = tabWidth.toPx() * indicator.value }
                    .frost(RoundedCornerShape(24.dp), selected = true))
                Row(Modifier.fillMaxWidth()) {
                    FeedTab(stringResource(Res.string.discover), vectorResource(if (tab == 0) Res.drawable.ic_home_fill else Res.drawable.ic_home), tab == 0, Modifier.weight(1f)) {
                        if (active) tab = 0
                    }
                    FeedTab(stringResource(Res.string.study), vectorResource(Res.drawable.ic_study), tab == 1, Modifier.weight(1f)) {
                        if (active) tab = 1
                    }
                    FeedTab(stringResource(Res.string.saved), vectorResource(if (tab == 2) Res.drawable.ic_favorite_fill else Res.drawable.ic_favorite), tab == 2, Modifier.weight(1f)) {
                        if (active) tab = 2
                    }
                }
            }
        }
    }
}


@Composable
private fun FeedTab(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = animateColorAsState(Color.White.copy(alpha = if (selected) 1f else .62f), FrostMotion.tab(), label = "tab-tint")
    FrostPress(onClick, modifier.height(48.dp).semantics { this.selected = selected }, glass = false, description = label) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, tint = tint.value, modifier = Modifier.size(23.dp))
            Spacer(Modifier.height(2.dp))
            Text(label, color = tint.value, fontWeight = FontWeight.Medium, fontSize = 11.sp)
        }
    }
}

@Serializable
@SerialName("search")
internal data class SearchDestination(val languageCode: String) : NavKey

@Serializable
@SerialName("discussion")
internal data class DiscussionDestination(val article: WikipediaArticle) : NavKey

@Serializable
@SerialName("article")
internal data class ArticleDestination(val article: WikipediaArticle) : NavKey

@Serializable
@SerialName("main")
internal data object MainDestination : NavKey

@Serializable
@SerialName("liked_articles")
internal data object LikedArticlesDestination : NavKey

private val navSerializationConfig = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(MainDestination::class, MainDestination.serializer())
            subclass(LikedArticlesDestination::class, LikedArticlesDestination.serializer())
            subclass(ArticleDestination::class, ArticleDestination.serializer())
            subclass(DiscussionDestination::class, DiscussionDestination.serializer())
            subclass(SearchDestination::class, SearchDestination.serializer())
        }
    }
}

@Composable
internal expect fun BrowserNavigation(backStack: NavBackStack<NavKey>)
