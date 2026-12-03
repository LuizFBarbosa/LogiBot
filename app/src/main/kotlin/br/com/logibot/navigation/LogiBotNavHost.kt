package br.com.logibot.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import br.com.logibot.game.ui.GameScreen
import br.com.logibot.ui.home.HomeScreen
import br.com.logibot.ui.achievements.AchievementsScreen
import br.com.logibot.ui.levels.LevelListScreen
import br.com.logibot.ui.settings.SettingsScreen

/** Grafo de navegação do app. */
@Composable
fun LogiBotNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = HomeRoute) {
        composable<HomeRoute> {
            HomeScreen(
                onPlay = { id -> nav.navigate(GameRoute(levelId = id)) },
                onChapters = { nav.navigate(ChapterMapRoute) },
                onSettings = { nav.navigate(SettingsRoute) },
                onAchievements = { nav.navigate(AchievementsRoute) },
            )
        }
        composable<ChapterMapRoute> {
            LevelListScreen(onOpen = { nav.navigate(GameRoute(it)) }, onBack = nav::popBackStack)
        }
        // GameViewModel lê "levelId" do SavedStateHandle (argumento da rota tipada).
        composable<GameRoute> {
            GameScreen(
                onBack = nav::popBackStack,
                // próxima fase substitui a atual na pilha
                onOpenLevel = { id -> nav.navigate(GameRoute(id)) { popUpTo<GameRoute> { inclusive = true } } },
                onLevels = { nav.navigate(ChapterMapRoute) { popUpTo<HomeRoute>() } },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(onBack = nav::popBackStack)
        }
        composable<AchievementsRoute> {
            AchievementsScreen(onBack = nav::popBackStack)
        }
    }
}

