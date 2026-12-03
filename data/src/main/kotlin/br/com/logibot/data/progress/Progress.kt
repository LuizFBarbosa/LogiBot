package br.com.logibot.data.progress

import br.com.logibot.engine.level.Level
import br.com.logibot.engine.metrics.BrainMetrics
import br.com.logibot.engine.metrics.LevelLuz
import br.com.logibot.engine.program.Program

data class LevelProgress(
    val levelId: String,
    val completed: Boolean,
    val stars: Int,
    val bestLuz: Int,
    val bestSlots: Int,
    val bestTicks: Int,
    val bestSolution: Program?,
    val levelHash: String,
    val predictionBonusClaimed: Boolean = false,
    val hintMaxUsed: Int = 0,
    val completedAt: Long?,
)

data class PlayerProfile(
    val totalLuz: Int = 0,
    val brainLevel: Int = 0,
    val fuses: Int = MAX_FUSES,
    val fusesUpdatedAt: Long = 0,
    val intuitionStreak: Int = 0,
) {
    companion object {
        const val MAX_FUSES = 3
    }
}

/** Uma fase resolvida (o que o jogo envia ao repositório). */
data class SolveResult(
    val levelId: String,
    val levelHash: String,
    val program: Program,
    val slots: Int,
    val ticks: Int,
    val luz: Int,
    val stars: Int,
)

data class RecordOutcome(
    val previous: LevelProgress?,
    val current: LevelProgress,
    /** A solução enviada virou a melhor (maior Luz; desempate: menos ticks). */
    val newBest: Boolean,
    val firstCompletion: Boolean,
)

/** Regras puras de progresso (testadas sem banco). */
object ProgressRules {

    /** Critério de melhor solução (seção 8): maior Luz; desempate: menos ticks; depois menos slots. */
    fun isBetter(r: SolveResult, prev: LevelProgress?): Boolean {
        if (prev == null || !prev.completed || prev.levelHash != r.levelHash) return true
        if (r.luz != prev.bestLuz) return r.luz > prev.bestLuz
        if (r.ticks != prev.bestTicks) return r.ticks < prev.bestTicks
        return r.slots < prev.bestSlots
    }

    /**
     * Junta o resultado ao progresso anterior. Se a fase mudou (hash diferente), os recordes
     * antigos não valem mais e são substituídos; a data da primeira conclusão é mantida.
     */
    fun merge(prev: LevelProgress?, r: SolveResult, now: Long): LevelProgress {
        val sameVersion = prev != null && prev.levelHash == r.levelHash && prev.completed
        val better = isBetter(r, prev)
        return LevelProgress(
            levelId = r.levelId,
            completed = true,
            stars = if (sameVersion) maxOf(prev!!.stars, r.stars) else r.stars,
            bestLuz = if (better) r.luz else prev!!.bestLuz,
            bestSlots = if (better) r.slots else prev!!.bestSlots,
            bestTicks = if (better) r.ticks else prev!!.bestTicks,
            bestSolution = if (better) r.program else prev!!.bestSolution,
            levelHash = r.levelHash,
            // o bônus do Prever vale para a mesma versão da fase, mesmo que tenha sido ganho antes de resolver
            predictionBonusClaimed = prev != null && prev.levelHash == r.levelHash && prev.predictionBonusClaimed,
            hintMaxUsed = prev?.hintMaxUsed ?: 0,
            completedAt = prev?.completedAt ?: now,
        )
    }

    /** Luz exibida da fase = melhor Luz + 10 se o bônus do Prever já foi ganho (só conta resolvida). */
    fun displayLuz(p: LevelProgress?): Int =
        if (p?.completed != true) 0 else p.bestLuz + if (p.predictionBonusClaimed) BrainMetrics.PREDICT_BONUS else 0

    /** Brilho de cada capítulo = Σ melhor Luz / Σ Luz máxima (fases não resolvidas contam 0). */
    fun chapterBrilho(levels: List<Level>, progress: Map<String, LevelProgress>): Map<Int, Double> =
        levels.groupBy { it.chapter }.mapValues { (_, ls) ->
            BrainMetrics.chapterBrilho(
                ls.map { l ->
                    val p = progress[l.id]
                    LevelLuz(displayLuz(p), BrainMetrics.maxLuz(l.predict.enabled))
                },
            )
        }

    /** Nível do cérebro = quantos módulos (capítulos) já evoluíram (Brilho >= 0,60). */
    fun brainLevel(brilho: Map<Int, Double>): Int = brilho.values.count(BrainMetrics::moduleEvolved)

    fun totalLuz(progress: Collection<LevelProgress>): Int = progress.sumOf { displayLuz(it) }
}

/** Fusíveis da dica 3 (seção 10): máx. 3; regeneram 1 a cada 30 min; +1 ao tirar 3 estrelas. */
object FuseRules {
    const val MAX = PlayerProfile.MAX_FUSES
    const val REGEN_MS = 30L * 60 * 1000

    /** Aplica a regeneração: (fusíveis atuais, nova âncora de tempo). */
    fun current(fuses: Int, updatedAt: Long, now: Long): Pair<Int, Long> {
        if (fuses >= MAX) return MAX to now
        val gained = ((now - updatedAt) / REGEN_MS).toInt().coerceAtLeast(0)
        val f = minOf(MAX, fuses + gained)
        return f to if (f >= MAX) now else updatedAt + gained * REGEN_MS
    }

    /** Tempo até o próximo fusível (null se já está cheio). */
    fun msUntilNext(fuses: Int, updatedAt: Long, now: Long): Long? {
        val (f, anchor) = current(fuses, updatedAt, now)
        return if (f >= MAX) null else REGEN_MS - (now - anchor)
    }

    fun apply(profile: PlayerProfile, now: Long): PlayerProfile {
        val (f, a) = current(profile.fuses, profile.fusesUpdatedAt, now)
        return profile.copy(fuses = f, fusesUpdatedAt = a)
    }

    /** Gasta 1 fusível; null se não há. A âncora de regeneração começa agora se estava cheio. */
    fun consume(profile: PlayerProfile, now: Long): PlayerProfile? {
        val p = apply(profile, now)
        if (p.fuses <= 0) return null
        return p.copy(fuses = p.fuses - 1, fusesUpdatedAt = if (p.fuses >= MAX) now else p.fusesUpdatedAt)
    }

    fun reward(profile: PlayerProfile, now: Long): PlayerProfile {
        val p = apply(profile, now)
        return p.copy(fuses = minOf(MAX, p.fuses + 1), fusesUpdatedAt = if (p.fuses + 1 >= MAX) now else p.fusesUpdatedAt)
    }
}

/** Liberação das dicas (seção 10). */
object HintRules {
    const val SECOND_HINT_DELAY_MS = 45_000L

    enum class Availability { FREE, LOCKED, NEEDS_FUSE }

    /**
     * Dica 1: livre. Dica 2: após 1 tentativa falha ou 45 s na fase. Dica 3: após 2 tentativas falhas
     * e custa 1 fusível (uma vez por fase: depois de comprada fica livre).
     */
    fun availability(level: Int, failedAttempts: Int, timeReached: Boolean, alreadyBought: Boolean): Availability = when (level) {
        1 -> Availability.FREE
        2 -> if (failedAttempts >= 1 || timeReached) Availability.FREE else Availability.LOCKED
        else -> when {
            failedAttempts < 2 && !alreadyBought -> Availability.LOCKED
            alreadyBought -> Availability.FREE
            else -> Availability.NEEDS_FUSE
        }
    }
}

/** Conquistas da v1 (ids estáveis; textos no app). */
enum class Achievement(val id: String) {
    PRIMEIRA_FAISCA("primeira_faisca"),
    TRES_ESTRELAS("tres_estrelas"),
    CINCO_PERFEITAS("cinco_perfeitas"),
    SEM_DICAS("sem_dicas"),
    CAPITULO_1("capitulo_1"),
    CAPITULO_2("capitulo_2"),
    CAPITULO_3("capitulo_3"),
    MODULO_EVOLUIDO("modulo_evoluido"),
    INTUICAO("intuicao"),
    CEREBRO_COMPLETO("cerebro_completo");

    companion object {
        fun fromId(id: String): Achievement? = entries.firstOrNull { it.id == id }
    }
}

object AchievementRules {
    /** Todas as conquistas que o estado atual merece (as já desbloqueadas continuam valendo). */
    fun earned(levels: List<Level>, progress: Map<String, LevelProgress>, profile: PlayerProfile): Set<Achievement> {
        val done = progress.values.filter { it.completed }
        val out = mutableSetOf<Achievement>()
        val first = levels.minWithOrNull(compareBy({ it.chapter }, { it.order }))
        if (first != null && progress[first.id]?.completed == true) out += Achievement.PRIMEIRA_FAISCA
        if (done.any { it.stars >= 3 }) out += Achievement.TRES_ESTRELAS
        if (done.count { it.stars >= 3 } >= 5) out += Achievement.CINCO_PERFEITAS
        val byChapter = levels.groupBy { it.chapter }
        for ((ch, ls) in byChapter) {
            val all = ls.all { progress[it.id]?.completed == true }
            if (all) {
                when (ch) { 1 -> out += Achievement.CAPITULO_1; 2 -> out += Achievement.CAPITULO_2; 3 -> out += Achievement.CAPITULO_3 }
                if (ls.all { (progress[it.id]?.hintMaxUsed ?: 0) == 0 }) out += Achievement.SEM_DICAS
            }
        }
        if (profile.brainLevel >= 1) out += Achievement.MODULO_EVOLUIDO
        if (profile.intuitionStreak >= 3) out += Achievement.INTUICAO
        if (levels.isNotEmpty() && levels.all { (progress[it.id]?.stars ?: 0) >= 3 }) out += Achievement.CEREBRO_COMPLETO
        return out
    }
}
