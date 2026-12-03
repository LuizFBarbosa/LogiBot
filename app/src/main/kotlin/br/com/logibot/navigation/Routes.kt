package br.com.logibot.navigation

import kotlinx.serialization.Serializable

/** Rotas tipadas do Navigation Compose. */
@Serializable data object HomeRoute

@Serializable data object ChapterMapRoute

@Serializable data class GameRoute(val levelId: String)

@Serializable data object SettingsRoute

@Serializable data object AchievementsRoute
