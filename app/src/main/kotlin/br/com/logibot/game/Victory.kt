package br.com.logibot.game

import br.com.logibot.data.levels.LevelRepository
import br.com.logibot.data.progress.LevelProgress
import br.com.logibot.data.progress.ProgressRepository
import br.com.logibot.data.progress.ProgressRules
import br.com.logibot.data.progress.SolveResult
import br.com.logibot.engine.level.Level
import br.com.logibot.engine.level.LocalizedText
import br.com.logibot.engine.level.ProgressView
import br.com.logibot.engine.metrics.BrainMetrics
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.sim.Trace

/** Tudo o que a tela de vitória mostra (calculado uma vez, ao resolver). */
data class VictoryInfo(
    val luz: Int,
    val stars: Int,
    val slots: Int,
    val ticks: Int,
    val parSlots: Int,
    val parTicks: Int,
    val slotScore: Double,
    val tickScore: Double,
    val newBest: Boolean,
    val previousBestLuz: Int?,
    val chapter: Int,
    val brilhoBefore: Double,
    val brilhoAfter: Double,
    /** O módulo da cabeça evoluiu agora (cruzou 0,60 com esta vitória). */
    val evolvedNow: Boolean,
    val newTerminals: List<LocalizedText>,
    val nextLevelId: String?,
) {
    val maxLuz: Boolean get() = luz >= BrainMetrics.BASE_MAX_LUZ
}

/** Calcula Luz/estrelas, grava o progresso e descobre o que foi desbloqueado. */
class VictoryRecorder(
    private val levels: LevelRepository,
    private val progress: ProgressRepository,
) {
    suspend fun record(level: Level, levelHash: String, program: Program, trace: Trace): VictoryInfo {
        val slots = trace.metrics.slotsUsed
        val ticks = trace.metrics.ticksUsed
        val luz = BrainMetrics.luz(level.parSlots, level.parTicks, slots, ticks)
        val stars = BrainMetrics.stars(level.parSlots, level.parTicks, slots, ticks)

        val allLevels = levels.levels().map { it.level }
        val chapter = levels.chapters().firstOrNull { it.number == level.chapter }
        val before = progress.all()
        val brilhoBefore = ProgressRules.chapterBrilho(allLevels, before)
        val unlockedBefore = chapter?.unlockedTerminals(view(before, brilhoBefore)).orEmpty().map { it.id }.toSet()

        val outcome = progress.recordSolved(SolveResult(level.id, levelHash, program, slots, ticks, luz, stars))

        val after = progress.all()
        val brilhoAfter = ProgressRules.chapterBrilho(allLevels, after)
        val newTerminals = chapter?.unlockedTerminals(view(after, brilhoAfter)).orEmpty()
            .filter { it.id !in unlockedBefore }.map { it.text }
        val ordered = allLevels.sortedWith(compareBy({ it.chapter }, { it.order }))
        val next = ordered.getOrNull(ordered.indexOfFirst { it.id == level.id } + 1)?.id
        val b0 = brilhoBefore[level.chapter] ?: 0.0
        val b1 = brilhoAfter[level.chapter] ?: 0.0

        return VictoryInfo(
            luz = luz,
            stars = stars,
            slots = slots,
            ticks = ticks,
            parSlots = level.parSlots,
            parTicks = level.parTicks,
            slotScore = BrainMetrics.slotScore(level.parSlots, slots),
            tickScore = BrainMetrics.tickScore(level.parTicks, ticks),
            newBest = outcome.newBest,
            previousBestLuz = outcome.previous?.takeIf { it.completed }?.bestLuz,
            chapter = level.chapter,
            brilhoBefore = b0,
            brilhoAfter = b1,
            evolvedNow = !BrainMetrics.moduleEvolved(b0) && BrainMetrics.moduleEvolved(b1),
            newTerminals = newTerminals,
            nextLevelId = next,
        )
    }

    private fun view(progress: Map<String, LevelProgress>, brilho: Map<Int, Double>) = object : ProgressView {
        override fun isLevelCompleted(levelId: String) = progress[levelId]?.completed == true
        override fun chapterBrilho(chapter: Int) = brilho[chapter] ?: 0.0
    }
}
