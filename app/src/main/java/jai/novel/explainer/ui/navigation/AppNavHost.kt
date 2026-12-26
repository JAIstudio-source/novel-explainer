package jai.novel.explainer.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import jai.novel.explainer.AppContainer
import jai.novel.explainer.ui.bible.StoryBibleScreen
import jai.novel.explainer.ui.editor.BookEditorScreen
import jai.novel.explainer.ui.library.LibraryScreen
import jai.novel.explainer.ui.reader.ReaderScreen
import jai.novel.explainer.ui.settings.SettingsScreen

object Routes {
    const val LIBRARY = "library"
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

    NavHost(
        navController = navController,
        startDestination = Routes.LIBRARY
    ) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                container = container,
                onOpenBook = { bookId -> navController.navigate(Routes.reader(bookId)) },
                onEditBook = { bookId -> navController.navigate(Routes.editor(bookId)) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) }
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
        ) { backStackEntry ->
            val bookId = backStackEntry.arguments?.getString("bookId").orEmpty()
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
        ) { backStackEntry ->
            val bookId = backStackEntry.arguments?.getString("bookId").orEmpty()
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
        ) { backStackEntry ->
            val bookId = backStackEntry.arguments?.getString("bookId").orEmpty()
            val upToPage = backStackEntry.arguments?.getInt("upToPage") ?: 1
            StoryBibleScreen(
                bookId = bookId,
                upToPage = upToPage,
                container = container,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
