package com.github.terrakok.wikwok

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.github.terrakok.wikwok.ui.GlassWhite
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
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) {
            val backStack = rememberNavBackStack(navSerializationConfig, MainDestination)
            BrowserNavigation(backStack)
            Box(Modifier.fillMaxSize()) {
            NavDisplay(
                modifier = Modifier.fillMaxSize(),
                backStack = backStack,
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator()
                ),
                entryProvider = entryProvider {
                    entry<MainDestination> {
                        WikipediaScreen(onLikedArticlesClick = { backStack.add(LikedArticlesDestination) })
                    }
                    entry<LikedArticlesDestination> {
                        LikedArticlesScreen()
                    }
                }
            )

            val isSaved = backStack.size > 1
            Row(
                Modifier.align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("FFTB", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                Spacer(Modifier.width(10.dp))
                Text(if (isSaved) "Saved" else "Discover", color = Color.White.copy(alpha = .76f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }

            val navShape = RoundedCornerShape(26.dp)
            Row(
                Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .widthIn(max = 420.dp).fillMaxWidth()
                    .clip(navShape).background(Color(0xFF101218).copy(alpha = .94f))
                    .border(1.dp, GlassWhite, navShape).padding(5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                FeedTab("Discover", vectorResource(Res.drawable.ic_family_star), !isSaved, Modifier.weight(1f)) {
                    if (isSaved) backStack.removeLastOrNull()
                }
                FeedTab("Saved", vectorResource(Res.drawable.ic_favorite_fill), isSaved, Modifier.weight(1f)) {
                    if (!isSaved) backStack.add(LikedArticlesDestination)
                }
            }
            }
        }
    }
}


@Composable
private fun FeedTab(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val background by animateColorAsState(if (selected) Color.White.copy(alpha = .14f) else Color.Transparent, tween(200))
    val shape = RoundedCornerShape(21.dp)
    Row(modifier.clip(shape).background(background).clickable(onClick = onClick).height(48.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White.copy(alpha = if (selected) 1f else .65f), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = Color.White.copy(alpha = if (selected) 1f else .65f), fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp)
    }
}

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
        }
    }
}

@Composable
internal expect fun BrowserNavigation(backStack: NavBackStack<NavKey>)
