package jai.novel.explainer.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import jai.novel.explainer.AppContainer
import jai.novel.explainer.ui.bible.StoryBibleScreen
import jai.novel.explainer.ui.editor.BookEditorScreen
import jai.novel.explainer.ui.library.LibraryScreen
import jai.novel.explainer.ui.reader.ReadListScreen
import jai.novel.explainer.ui.reader.ReaderScreen
import jai.novel.explainer.ui.settings.SettingsScreen
import jai.novel.explainer.ui.theme.MotionTokens
import kotlinx.coroutines.launch

object Routes {
    const val LIBRARY = "library"
    const val READER_LIST = "reader_list"
    const val SETTINGS = "settings"
    const val READER = "reader/{bookId}"
    const val EDITOR = "editor/{bookId}"
    const val STORY_BIBLE = "story_bible/{bookId}/{upToPage}"

    fun reader(bookId: String) = "reader/$bookId"
    fun editor(bookId: String) = "editor/$bookId"
    fun storyBible(bookId: String, upToPage: Int) = "story_bible/$bookId/${upToPage.coerceAtLeast(1)}"
}

@Composable
fun AppNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val books by container.database.bookDao().observeAll().collectAsState(initial = emptyList())

    val showBottomBar = currentRoute == Routes.LIBRARY ||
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

        AnimatedVisibility(
            visible = showBottomBar,
            enter = slideInVertically(tween(MotionTokens.DURATION_MEDIUM, easing = MotionTokens.EaseOutQuint)) { it } +
                fadeIn(tween(MotionTokens.DURATION_FAST)),
            exit = slideOutVertically(tween(MotionTokens.DURATION_FAST, easing = MotionTokens.EaseInCubic)) { it } +
                fadeOut(tween(MotionTokens.DURATION_FAST)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            FloatingBottomNavBar(
                currentRoute = currentRoute,
                onSelectLibrary = {
                    if (currentRoute != Routes.LIBRARY) {
                        navController.popBackStack(Routes.LIBRARY, inclusive = false)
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
                            launchSingleTop = true
                        }
                    }
                }
            )
        }
    }
}
