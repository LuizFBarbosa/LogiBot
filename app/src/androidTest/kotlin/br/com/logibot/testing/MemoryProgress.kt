package br.com.logibot.testing

import br.com.logibot.data.levels.LevelRepository
import br.com.logibot.data.progress.Achievement
import br.com.logibot.data.progress.AchievementRules
import br.com.logibot.data.progress.FuseRules
import br.com.logibot.data.progress.LevelProgress
import br.com.logibot.data.progress.PlayerProfile
import br.com.logibot.data.progress.ProgressRepository
import br.com.logibot.data.progress.ProgressRules
import br.com.logibot.data.progress.RecordOutcome
import br.com.logibot.data.progress.SolveResult
import br.com.logibot.data.settings.AppSettings
import br.com.logibot.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Progresso em memória (mesmas regras do Room) para testes de UI. */
class MemoryProgress(private val levels: LevelRepository) : ProgressRepository {
    private val state = MutableStateFlow<Map<String, LevelProgress>>(emptyMap())
    private fun clockNow() = 0L
    override fun observeProgress(): Flow<Map<String, LevelProgress>> = state
    override fun observeProfile(): Flow<PlayerProfile> = state.map { profileState.copy(totalLuz = ProgressRules.totalLuz(it.values)) }
    private var profileState = PlayerProfile()
    val achievements = MutableStateFlow<Set<String>>(emptySet())
    override suspend fun revalidate(levelId: String, newHash: String) {
        state.update { m -> m[levelId]?.let { m + (levelId to it.copy(levelHash = newHash)) } ?: m }
    }
    override suspend fun discardBest(levelId: String) {
        state.update { m -> m[levelId]?.let { m + (levelId to it.copy(bestSolution = null, bestLuz = 0, stars = 0, completed = false)) } ?: m }
    }
    override suspend fun profile(): PlayerProfile = FuseRules.apply(profileState, clockNow())
    override suspend fun useFuse(): Boolean {
        profileState = FuseRules.consume(profile(), clockNow()) ?: return false
        return true
    }
    override suspend fun recordHintUsed(levelId: String, levelHash: String, hintLevel: Int) {
        state.update { m ->
            val e = m[levelId] ?: LevelProgress(levelId, false, 0, 0, 0, 0, null, levelHash, completedAt = null)
            m + (levelId to e.copy(hintMaxUsed = maxOf(e.hintMaxUsed, hintLevel)))
        }
    }
    override suspend fun recordPrediction(levelId: String, levelHash: String, correct: Boolean): Boolean {
        profileState = profileState.copy(intuitionStreak = if (correct) profileState.intuitionStreak + 1 else 0)
        if (!correct) return false
        val e = state.value[levelId] ?: LevelProgress(levelId, false, 0, 0, 0, 0, null, levelHash, completedAt = null)
        if (e.predictionBonusClaimed) return false
        state.update { it + (levelId to e.copy(predictionBonusClaimed = true)) }
        return true
    }
    override fun observeAchievements(): Flow<Set<String>> = achievements
    override suspend fun refreshAchievements(): List<Achievement> {
        val earned = AchievementRules.earned(levels.levels().map { it.level }, state.value, profile().copy(
            brainLevel = ProgressRules.brainLevel(ProgressRules.chapterBrilho(levels.levels().map { it.level }, state.value)),
        ))
        val fresh = earned.filter { it.id !in achievements.value }
        achievements.update { it + fresh.map { a -> a.id } }
        return fresh
    }

    override fun observeChapterBrilho(): Flow<Map<Int, Double>> =
        state.map { ProgressRules.chapterBrilho(levels.levels().map { e -> e.level }, it) }
    override suspend fun get(levelId: String) = state.value[levelId]
    override suspend fun all() = state.value
    override suspend fun recordSolved(result: SolveResult): RecordOutcome {
        val prev = state.value[result.levelId]
        val merged = ProgressRules.merge(prev, result, 0)
        state.update { it + (result.levelId to merged) }
        return RecordOutcome(prev, merged, ProgressRules.isBetter(result, prev), prev?.completed != true)
    }
}

class StaticSettings : SettingsRepository {
    override val settings: Flow<AppSettings> = MutableStateFlow(AppSettings(reduceMotion = true, predictEnabled = false))
    override suspend fun update(transform: (AppSettings) -> AppSettings) = Unit
}
