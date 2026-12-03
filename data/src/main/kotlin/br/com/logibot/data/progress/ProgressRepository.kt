package br.com.logibot.data.progress

import androidx.room.withTransaction
import br.com.logibot.data.db.AchievementEntity
import br.com.logibot.data.db.LevelProgressEntity
import br.com.logibot.data.db.LogiBotDatabase
import br.com.logibot.data.db.PlayerProfileEntity
import br.com.logibot.data.levels.LevelRepository
import br.com.logibot.engine.program.ProgramFormatException
import br.com.logibot.engine.program.ProgramJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Relógio injetável (testes determinísticos). */
fun interface Clock {
    fun now(): Long
}

interface ProgressRepository {
    fun observeProgress(): Flow<Map<String, LevelProgress>>
    fun observeProfile(): Flow<PlayerProfile>
    /** Brilho por capítulo, recalculado a cada mudança de progresso. */
    fun observeChapterBrilho(): Flow<Map<Int, Double>>
    suspend fun get(levelId: String): LevelProgress?
    suspend fun all(): Map<String, LevelProgress>
    suspend fun recordSolved(result: SolveResult): RecordOutcome

    /** A fase mudou, mas a melhor solução ainda resolve: adota o novo hash (seção 8). */
    suspend fun revalidate(levelId: String, newHash: String)

    /** A fase mudou e a melhor solução não resolve mais: descarta o fantasma e os recordes. */
    suspend fun discardBest(levelId: String)

    /** Perfil com a regeneração de fusíveis aplicada. */
    suspend fun profile(): PlayerProfile

    /** Gasta 1 fusível (dica 3). false se não há fusível. */
    suspend fun useFuse(): Boolean

    /** Registra o maior nível de dica visto na fase (afeta só a conquista "Sem Dicas"). */
    suspend fun recordHintUsed(levelId: String, levelHash: String, hintLevel: Int)

    /**
     * Registra uma previsão (Modo Prever): atualiza a sequência de Intuição e, se certa, ganha o bônus
     * (+10 Luz uma única vez por fase). Retorna true se o bônus foi ganho agora.
     */
    suspend fun recordPrediction(levelId: String, levelHash: String, correct: Boolean): Boolean

    fun observeAchievements(): Flow<Set<String>>

    /** Avalia as regras de conquista e grava as novas; retorna as recém-desbloqueadas. */
    suspend fun refreshAchievements(): List<Achievement>
}

@Singleton
class RoomProgressRepository @Inject constructor(
    private val db: LogiBotDatabase,
    private val levels: LevelRepository,
    private val clock: Clock,
) : ProgressRepository {

    private val dao = db.progressDao()

    override fun observeProgress(): Flow<Map<String, LevelProgress>> =
        dao.observeAll().map { list -> list.associate { it.levelId to it.toDomain() } }

    override fun observeProfile(): Flow<PlayerProfile> = dao.observeProfile().map { it?.toDomain() ?: PlayerProfile() }

    override fun observeChapterBrilho(): Flow<Map<Int, Double>> =
        combine(flow { emit(levels.levels().map { it.level }) }, observeProgress()) { ls, progress ->
            ProgressRules.chapterBrilho(ls, progress)
        }

    override suspend fun get(levelId: String): LevelProgress? = dao.get(levelId)?.toDomain()

    override suspend fun all(): Map<String, LevelProgress> = dao.all().associate { it.levelId to it.toDomain() }

    override suspend fun revalidate(levelId: String, newHash: String) {
        dao.get(levelId)?.let { dao.upsert(it.copy(levelHash = newHash)) }
    }

    override suspend fun profile(): PlayerProfile {
        val now = clock.now()
        return FuseRules.apply(dao.profile()?.toDomain() ?: PlayerProfile(fusesUpdatedAt = now), now)
    }

    override suspend fun useFuse(): Boolean = db.withTransaction {
        val next = FuseRules.consume(profile(), clock.now()) ?: return@withTransaction false
        dao.upsertProfile(next.toEntity())
        true
    }

    override suspend fun recordHintUsed(levelId: String, levelHash: String, hintLevel: Int) = db.withTransaction {
        val e = dao.get(levelId) ?: emptyRow(levelId, levelHash)
        if (hintLevel > e.hintMaxUsed) dao.upsert(e.copy(hintMaxUsed = hintLevel))
    }

    override suspend fun recordPrediction(levelId: String, levelHash: String, correct: Boolean): Boolean = db.withTransaction {
        val p = profile()
        dao.upsertProfile(p.copy(intuitionStreak = if (correct) p.intuitionStreak + 1 else 0).toEntity())
        if (!correct) return@withTransaction false
        val e = dao.get(levelId) ?: emptyRow(levelId, levelHash)
        if (e.predictionBonusClaimed && e.levelHash == levelHash) return@withTransaction false
        dao.upsert(e.copy(predictionBonusClaimed = true, levelHash = levelHash))
        // a Luz total muda se a fase já estava resolvida
        val all = dao.all().map { it.toDomain() }
        dao.profile()?.let { dao.upsertProfile(it.copy(totalLuz = ProgressRules.totalLuz(all))) }
        true
    }

    override fun observeAchievements(): Flow<Set<String>> = dao.observeAchievements().map { l -> l.map { it.id }.toSet() }

    override suspend fun refreshAchievements(): List<Achievement> {
        val levelList = levels.levels().map { it.level }
        return db.withTransaction {
            val earned = AchievementRules.earned(levelList, all(), profile())
            val now = clock.now()
            earned.filter { dao.unlock(AchievementEntity(it.id, now)) > 0 }
        }
    }

    private fun emptyRow(levelId: String, levelHash: String) =
        LevelProgressEntity(levelId, false, 0, 0, 0, 0, null, levelHash, false, 0, null)

    override suspend fun discardBest(levelId: String) {
        dao.get(levelId)?.let { dao.upsert(it.copy(bestSolutionJson = null, bestLuz = 0, stars = 0, completed = false, predictionBonusClaimed = false)) }
    }

    override suspend fun recordSolved(result: SolveResult): RecordOutcome {
        val allLevels = levels.levels().map { it.level }
        return db.withTransaction {
            val prev = dao.get(result.levelId)?.toDomain()
            val merged = ProgressRules.merge(prev, result, clock.now())
            dao.upsert(merged.toEntity())

            val progress = dao.all().map { it.toDomain() }
            val brilho = ProgressRules.chapterBrilho(allLevels, progress.associateBy { it.levelId })
            val now = clock.now()
            var profile = FuseRules.apply(dao.profile()?.toDomain() ?: PlayerProfile(fusesUpdatedAt = now), now)
            if (result.stars >= 3) profile = FuseRules.reward(profile, now) // +1 fusível ao tirar 3 estrelas
            dao.upsertProfile(
                profile.copy(totalLuz = ProgressRules.totalLuz(progress), brainLevel = ProgressRules.brainLevel(brilho)).toEntity(),
            )
            RecordOutcome(
                previous = prev,
                current = merged,
                newBest = ProgressRules.isBetter(result, prev),
                firstCompletion = prev?.completed != true,
            )
        }
    }
}

internal fun LevelProgressEntity.toDomain() = LevelProgress(
    levelId = levelId,
    completed = completed,
    stars = stars,
    bestLuz = bestLuz,
    bestSlots = bestSlots,
    bestTicks = bestTicks,
    bestSolution = bestSolutionJson?.let {
        try { ProgramJson.decodeFromString(it) } catch (_: ProgramFormatException) { null }
    },
    levelHash = levelHash,
    predictionBonusClaimed = predictionBonusClaimed,
    hintMaxUsed = hintMaxUsed,
    completedAt = completedAt,
)

internal fun LevelProgress.toEntity() = LevelProgressEntity(
    levelId = levelId,
    completed = completed,
    stars = stars,
    bestLuz = bestLuz,
    bestSlots = bestSlots,
    bestTicks = bestTicks,
    bestSolutionJson = bestSolution?.let(ProgramJson::encodeToString),
    levelHash = levelHash,
    predictionBonusClaimed = predictionBonusClaimed,
    hintMaxUsed = hintMaxUsed,
    completedAt = completedAt,
)

internal fun PlayerProfileEntity.toDomain() = PlayerProfile(totalLuz, brainLevel, fuses, fusesUpdatedAt, intuitionStreak)

internal fun PlayerProfile.toEntity() = PlayerProfileEntity(1, totalLuz, brainLevel, fuses, fusesUpdatedAt, intuitionStreak)
