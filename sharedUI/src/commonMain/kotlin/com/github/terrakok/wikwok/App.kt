package com.github.terrakok.wikwok

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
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
            val chromeHaze = rememberHazeState()
            Box(Modifier.fillMaxSize()) {
            NavDisplay(
                modifier = Modifier.fillMaxSize().hazeSource(chromeHaze),
                backStack = backStack,
                transitionSpec = { (fadeIn(FrostMotion.fade()) + slideInVertically(FrostMotion.settle()) { it / 8 }) togetherWith fadeOut(FrostMotion.fade()) },
                popTransitionSpec = { fadeIn(FrostMotion.fade()) togetherWith (fadeOut(FrostMotion.fade()) + slideOutVertically(FrostMotion.settle()) { it / 8 }) },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator()
                ),
                entryProvider = entryProvider {
                    entry<MainDestination> {
                        WikipediaScreen(onOpenArticle = { backStack.add(ArticleDestination(it)) })
                    }
                    entry<LikedArticlesDestination> {
                        LikedArticlesScreen(onOpenArticle = { backStack.add(ArticleDestination(it)) })
                    }
                    entry<ArticleDestination> { destination ->
                        ArticleReaderScreen(destination.article, onBack = { backStack.removeLastOrNull() })
                    }
                }
            )

            val isSaved = backStack.lastOrNull() == LikedArticlesDestination
            if (backStack.lastOrNull() !is ArticleDestination) {
                Row(
                    Modifier.align(Alignment.TopStart)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("fftb", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.8).sp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(if (isSaved) Res.string.saved else Res.string.discover),
                        color = Color.White.copy(alpha = .9f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 22.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center) {
                    BoxWithConstraints(Modifier.widthIn(max = 260.dp).fillMaxWidth()
                        .backdropGlass(chromeHaze, RoundedCornerShape(28.dp)).padding(4.dp)) {
                        val target = if (isSaved) maxWidth / 2 else 0.dp
                        val indicator by androidx.compose.animation.core.animateDpAsState(target, FrostMotion.settle())
                        Box(Modifier.width(maxWidth / 2).height(48.dp)
                            .graphicsLayer { translationX = indicator.toPx() }
                            .frost(RoundedCornerShape(24.dp), selected = true))
                        Row(Modifier.fillMaxWidth()) {
                            FeedTab(stringResource(Res.string.discover), vectorResource(Res.drawable.ic_home), !isSaved, Modifier.weight(1f)) {
                                if (isSaved) backStack.removeLastOrNull()
                            }
                            FeedTab(stringResource(Res.string.saved), vectorResource(if (isSaved) Res.drawable.ic_favorite_fill else Res.drawable.ic_favorite), isSaved, Modifier.weight(1f)) {
                                if (!isSaved) backStack.add(LikedArticlesDestination)
                            }
                        }
                    }
                }
            }
            }
        }
    }
}


@Composable
private fun FeedTab(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint by animateColorAsState(Color.White.copy(alpha = if (selected) 1f else .62f), FrostMotion.fade())
    FrostPress(onClick, modifier.height(48.dp), glass = false, description = label) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(23.dp))
            Spacer(Modifier.height(2.dp))
            Text(label, color = tint, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, fontSize = 11.sp)
        }
    }
}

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
        }
    }
}

@Composable
internal expect fun BrowserNavigation(backStack: NavBackStack<NavKey>)
