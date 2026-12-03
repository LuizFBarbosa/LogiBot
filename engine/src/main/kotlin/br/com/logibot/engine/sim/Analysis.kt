package br.com.logibot.engine.sim

import br.com.logibot.engine.Pos
import br.com.logibot.engine.level.Level
import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.world.SphereStatus
import br.com.logibot.engine.world.World

/** Diagnóstico gratuito (seção 10): o que deu errado, em que tick e em qual bloco. */
data class Diagnosis(
    val reason: FailureReason?,
    val timeout: TimeoutKind?,
    val tick: Int,
    /** Snapshot para onde o scrubber salta. */
    val snapshotIndex: Int,
    val blockPath: BlockPath?,
)

object Diagnostics {
    /** null se a fase foi resolvida. */
    fun of(trace: Trace): Diagnosis? = when (val o = trace.outcome) {
        Outcome.Solved -> null
        is Outcome.Failed -> Diagnosis(o.reason, null, o.tick, trace.snapshots.lastIndex, o.blockPath)
        is Outcome.Timeout -> Diagnosis(null, o.kind, o.tick, trace.snapshots.lastIndex, o.blockPath)
    }
}

/** Previsão do jogador (Modo Prever, seção 11). */
sealed interface Prediction {
    /** Onde a esfera [sphere] vai parar. */
    data class SphereTile(val sphere: Int, val tile: Pos) : Prediction

    /** Quais termos (receptores, lâmpadas, tanques) estarão ativos no fim. */
    data class ActiveTerms(val active: Set<String>) : Prediction
}

enum class SurpriseKind {
    /** A esfera passou pelo tile previsto e seguiu em frente. */
    PASSED_THROUGH,
    /** A esfera parou em outro lugar. */
    SETTLED_ELSEWHERE,
    /** Um termo previsto como apagado acendeu. */
    UNEXPECTED_ACTIVE,
    /** Um termo previsto como aceso nunca acendeu. */
    NEVER_ACTIVE,
}

data class PredictionResult(
    val correct: Boolean,
    /** Primeiro snapshot em que a realidade se separa da previsão (null se acertou). */
    val surpriseIndex: Int?,
    val surpriseKind: SurpriseKind?,
    /** Tile real (esfera) ou id do termo que surpreendeu. */
    val actualTile: Pos? = null,
    val surpriseTerm: String? = null,
    val actualActive: Set<String> = emptySet(),
)

object PredictionJudge {

    /** Termos que podem ser marcados no modo "receiversActive". */
    fun terms(level: Level): List<String> {
        val w = level.initialWorld
        return w.receivers.map { it.id } + w.lamps.map { it.id } + w.tanks.map { it.id }
    }

    /** Tiles onde uma esfera pode terminar (tudo que não é parede). */
    fun candidateTiles(level: Level): Set<Pos> {
        val g = level.grid
        return (0 until g.height).flatMap { y -> (0 until g.width).map { x -> Pos(x, y) } }
            .filter { g[it] != br.com.logibot.engine.world.Tile.WALL }.toSet()
    }

    private fun spherePos(w: World, i: Int): Pos? = w.spheres.getOrNull(i)?.takeIf { it.status != SphereStatus.CARRIED }?.pos

    fun judge(trace: Trace, prediction: Prediction): PredictionResult = when (prediction) {
        is Prediction.SphereTile -> judgeSphere(trace, prediction)
        is Prediction.ActiveTerms -> judgeTerms(trace, prediction)
    }

    private fun judgeSphere(trace: Trace, p: Prediction.SphereTile): PredictionResult {
        val snaps = trace.snapshots
        val actual = spherePos(trace.finalSnapshot.world, p.sphere)
        if (actual == p.tile) return PredictionResult(true, null, null, actualTile = actual)
        // Passou pelo tile previsto? Surpresa = quando saiu dele.
        val visited = snaps.indexOfFirst { spherePos(it.world, p.sphere) == p.tile }
        if (visited >= 0) {
            val left = (visited + 1 until snaps.size).firstOrNull { spherePos(snaps[it].world, p.sphere) != p.tile } ?: snaps.lastIndex
            return PredictionResult(false, left, SurpriseKind.PASSED_THROUGH, actualTile = actual)
        }
        // Senão: o momento em que a esfera chegou ao estado final (última mudança).
        val finalState = trace.finalSnapshot.world.spheres.getOrNull(p.sphere)
        var settled = snaps.lastIndex
        while (settled > 0 && snaps[settled - 1].world.spheres.getOrNull(p.sphere) == finalState) settled--
        return PredictionResult(false, settled, SurpriseKind.SETTLED_ELSEWHERE, actualTile = actual)
    }

    private fun judgeTerms(trace: Trace, p: Prediction.ActiveTerms): PredictionResult {
        val snaps = trace.snapshots
        val fin = trace.finalSnapshot.world
        val ids = (fin.receivers.map { it.id } + fin.lamps.map { it.id } + fin.tanks.map { it.id })
        val actual = ids.filter(fin::isActive).toSet()
        if (actual == p.active) return PredictionResult(true, null, null, actualActive = actual)
        val unexpected = actual - p.active
        if (unexpected.isNotEmpty()) {
            val (id, idx) = unexpected.map { id -> id to snaps.indexOfFirst { it.world.isActive(id) } }.minBy { it.second }
            return PredictionResult(false, idx, SurpriseKind.UNEXPECTED_ACTIVE, surpriseTerm = id, actualActive = actual)
        }
        val missing = (p.active - actual).sorted().first()
        return PredictionResult(false, snaps.lastIndex, SurpriseKind.NEVER_ACTIVE, surpriseTerm = missing, actualActive = actual)
    }
}
