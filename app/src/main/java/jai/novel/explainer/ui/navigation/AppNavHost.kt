package jai.novel.explainer.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jai.novel.explainer.core.database.ReadingPositionEntity
import jai.novel.explainer.ui.theme.LocalReaderPalette
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import jai.novel.explainer.AppContainer
import jai.novel.explainer.data.crawler.CloudflareSolver
import jai.novel.explainer.ui.bible.StoryBibleScreen
import jai.novel.explainer.ui.crawler.CloudflareWebViewDialog
import jai.novel.explainer.ui.crawler.DiscoverScreen
import jai.novel.explainer.ui.crawler.NovelDetailScreen
import jai.novel.explainer.ui.editor.BookEditorScreen
import jai.novel.explainer.ui.library.LibraryScreen
import jai.novel.explainer.ui.reader.ReadListScreen
import jai.novel.explainer.ui.reader.ReaderScreen
import jai.novel.explainer.ui.settings.SettingsScreen
import jai.novel.explainer.ui.theme.MotionTokens
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder

object Routes {
    const val LIBRARY = "library"
    const val DISCOVER = "discover"
    const val READER_LIST = "reader_list"
    const val SETTINGS = "settings"
    const val READER = "reader/{bookId}"
    const val EDITOR = "editor/{bookId}"
    const val STORY_BIBLE = "story_bible/{bookId}/{upToPage}"
    const val NOVEL_DETAIL = "novel_detail/{sourceId}/{encodedUrl}"

    fun reader(bookId: String) = "reader/$bookId"
    fun editor(bookId: String) = "editor/$bookId"
    fun storyBible(bookId: String, upToPage: Int) = "story_bible/$bookId/${upToPage.coerceAtLeast(1)}"
    fun novelDetail(sourceId: String, url: String): String {
        val encoded = URLEncoder.encode(url, "UTF-8")
        return "novel_detail/$sourceId/$encoded"
    }
}

@Composable
fun AppNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val books by container.database.bookDao().observeAll().collectAsState(initial = emptyList())
    val pendingCfChallenge by CloudflareSolver.pendingChallenge.collectAsState()

    if (pendingCfChallenge != null) {
        CloudflareWebViewDialog(request = pendingCfChallenge!!)
    }

    val showBottomBar = currentRoute == Routes.LIBRARY ||
        currentRoute == Routes.DISCOVER ||
        currentRoute == Routes.READER_LIST ||
        currentRoute == Routes.SETTINGS

    val navTween = tween<androidx.compose.ui.unit.IntOffset>(
        durationMillis = MotionTokens.DURATION_NAV,
        easing = MotionTokens.EaseOutQuint
    )
    val fadeInSpec = tween<Float>(
        durationMillis = MotionTokens.DURATION_MEDIUM,
        easing = MotionTokens.EaseOutQuint
    )
    val fadeOutSpec = tween<Float>(
        durationMillis = MotionTokens.DURATION_FAST,
        easing = MotionTokens.EaseInCubic
    )

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = Routes.LIBRARY,
            enterTransition = {
                slideInHorizontally(animationSpec = navTween) { fullWidth -> (fullWidth * 0.08f).toInt() } +
                    fadeIn(animationSpec = fadeInSpec)
            },
            exitTransition = {
                slideOutHorizontally(animationSpec = navTween) { fullWidth -> -(fullWidth * 0.05f).toInt() } +
                    fadeOut(animationSpec = fadeOutSpec)
            },
            popEnterTransition = {
                slideInHorizontally(animationSpec = navTween) { fullWidth -> -(fullWidth * 0.05f).toInt() } +
                    fadeIn(animationSpec = fadeInSpec)
            },
            popExitTransition = {
                slideOutHorizontally(animationSpec = navTween) { fullWidth -> (fullWidth * 0.08f).toInt() } +
                    fadeOut(animationSpec = fadeOutSpec)
            }
        ) {
            composable(Routes.LIBRARY) {
                LibraryScreen(
                    container = container,
                    onOpenBook = { bookId -> navController.navigate(Routes.reader(bookId)) },
                    onEditBook = { bookId -> navController.navigate(Routes.editor(bookId)) },
                    onOpenSettings = {
                        navController.navigate(Routes.SETTINGS) {
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(Routes.DISCOVER) {
                DiscoverScreen(
                    container = container,
                    onOpenNovelDetail = { sourceId, url ->
                        navController.navigate(Routes.novelDetail(sourceId, url))
                    },
                    onOpenBook = { bookId -> navController.navigate(Routes.reader(bookId)) }
                )
            }
            composable(
                route = Routes.NOVEL_DETAIL,
                arguments = listOf(
                    navArgument("sourceId") { type = NavType.StringType },
                    navArgument("encodedUrl") { type = NavType.StringType }
                )
            ) { entry ->
                val sourceId = entry.arguments?.getString("sourceId").orEmpty()
                val encodedUrl = entry.arguments?.getString("encodedUrl").orEmpty()
                val decodedUrl = runCatching { URLDecoder.decode(encodedUrl, "UTF-8") }.getOrDefault(encodedUrl)
                NovelDetailScreen(
                    sourceId = sourceId,
                    novelUrl = decodedUrl,
                    container = container,
                    onBack = { navController.popBackStack() },
                    onOpenBook = { bookId ->
                        navController.navigate(Routes.reader(bookId)) {
                            popUpTo(Routes.DISCOVER)
                        }
                    }
                )
            }
            composable(Routes.READER_LIST) {
                ReadListScreen(
                    container = container,
                    onOpenBook = { bookId -> navController.navigate(Routes.reader(bookId)) }
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    container = container,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Routes.READER,
                arguments = listOf(navArgument("bookId") { type = NavType.StringType })
            ) { entry ->
                val bookId = entry.arguments?.getString("bookId").orEmpty()
                ReaderScreen(
                    bookId = bookId,
                    container = container,
                    onBack = { navController.popBackStack() },
                    onEditBook = { navController.navigate(Routes.editor(bookId)) },
                    onOpenStoryBible = { upToPage -> navController.navigate(Routes.storyBible(bookId, upToPage)) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                )
            }
            composable(
                route = Routes.EDITOR,
                arguments = listOf(navArgument("bookId") { type = NavType.StringType })
            ) { entry ->
                val bookId = entry.arguments?.getString("bookId").orEmpty()
                BookEditorScreen(
                    bookId = bookId,
                    container = container,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Routes.STORY_BIBLE,
                arguments = listOf(
                    navArgument("bookId") { type = NavType.StringType },
                    navArgument("upToPage") { type = NavType.IntType }
                )
            ) { entry ->
                val bookId = entry.arguments?.getString("bookId").orEmpty()
                val upToPage = entry.arguments?.getInt("upToPage") ?: 1
                StoryBibleScreen(
                    bookId = bookId,
                    upToPage = upToPage,
                    container = container,
                    onBack = { navController.popBackStack() }
                )
            }
        }

        val playback by container.playerController.state.collectAsState()
        val showMiniPlayer = showBottomBar && playback.activeSegmentId != null && !playback.activeBookId.isNullOrBlank()

        AnimatedVisibility(
            visible = showBottomBar,
            enter = slideInVertically(tween(MotionTokens.DURATION_MEDIUM, easing = MotionTokens.EaseOutQuint)) { it } +
                fadeIn(tween(MotionTokens.DURATION_FAST)),
            exit = slideOutVertically(tween(MotionTokens.DURATION_FAST, easing = MotionTokens.EaseInCubic)) { it } +
                fadeOut(tween(MotionTokens.DURATION_FAST)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Smooth floating mini audio pill when leaving Reader with audio active
                AnimatedVisibility(
                    visible = showMiniPlayer,
                    enter = slideInVertically(tween(MotionTokens.DURATION_MEDIUM, easing = MotionTokens.EaseOutQuint)) { it / 2 } +
                        fadeIn(tween(MotionTokens.DURATION_FAST)),
                    exit = slideOutVertically(tween(MotionTokens.DURATION_FAST, easing = MotionTokens.EaseInCubic)) { it / 2 } +
                        fadeOut(tween(MotionTokens.DURATION_FAST))
                ) {
                    val palette = LocalReaderPalette.current
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.divider),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .clickable {
                                val targetBookId = playback.activeBookId
                                if (!targetBookId.isNullOrBlank()) {
                                    navController.navigate(Routes.reader(targetBookId)) {
                                        launchSingleTop = true
                                    }
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(palette.accentSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playback.activeBookTitle ?: "Playing audio",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (playback.isPlaying) "Playing • tap to return" else "Paused • tap to return",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textMuted,
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                onClick = { container.playerController.togglePlayPause() },
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent)
                            ) {
                                Icon(
                                    imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playback.isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            IconButton(
                                onClick = {
                                    val activeBookId = playback.activeBookId
                                    val activeSegId = playback.activeSegmentId
                                    val posMs = playback.positionMs
                                    scope.launch {
                                        if (!activeBookId.isNullOrBlank()) {
                                            val existing = container.database.readingPositionDao().get(activeBookId)
                                            container.database.readingPositionDao().upsert(
                                                ReadingPositionEntity(
                                                    bookId = activeBookId,
                                                    currentPage = existing?.currentPage ?: 1,
                                                    currentSegmentId = activeSegId,
                                                    audioPositionMs = posMs,
                                                    updatedAt = System.currentTimeMillis()
                                                )
                                            )
                                        }
                                    }
                                    container.playerController.stopAndClear()
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Stop audio and save progress",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                FloatingBottomNavBar(
                    currentRoute = currentRoute,
                    onSelectLibrary = {
                        if (currentRoute != Routes.LIBRARY) {
                            navController.popBackStack(Routes.LIBRARY, inclusive = false)
                        }
                    },
                    onSelectDiscover = {
                        if (currentRoute != Routes.DISCOVER) {
                            navController.navigate(Routes.DISCOVER) {
                                popUpTo(Routes.LIBRARY) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    onContinueReading = {
                        if (currentRoute != Routes.READER_LIST) {
                            navController.navigate(Routes.READER_LIST) {
                                popUpTo(Routes.LIBRARY) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    onSelectSettings = {
                        if (currentRoute != Routes.SETTINGS) {
                            navController.navigate(Routes.SETTINGS) {
                                popUpTo(Routes.LIBRARY) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    }
                )
            }
        }
    }
}
