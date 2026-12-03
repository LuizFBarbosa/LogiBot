package br.com.logibot.game

import br.com.logibot.engine.Pos
import br.com.logibot.engine.level.PredictMode
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.engine.sim.PredictionResult
import br.com.logibot.engine.sim.Trace

/** Fantasma (seção 8): desligado, melhor solução do jogador ou solução de referência (após concluir). */
enum class GhostMode { OFF, BEST, REFERENCE }

/** Modo Prever (seção 11). */
data class PredictionUi(
    val mode: PredictMode,
    /** Índice da esfera-alvo (modo sphereFinalTile). */
    val sphere: Int = 0,
    val candidateTiles: Set<Pos> = emptySet(),
    val terms: List<String> = emptyList(),
    val selectedTile: Pos? = null,
    val selectedTerms: Set<String> = emptySet(),
    val phase: Phase = Phase.ASKING,
    val result: PredictionResult? = null,
    val bonusClaimed: Boolean = false,
) {
    enum class Phase { ASKING, WATCHING, RESULT }

    val canConfirm: Boolean get() = mode != PredictMode.SPHERE_FINAL_TILE || selectedTile != null
}

/** Efeitos de uma vez (som/vibração) emitidos pelo ViewModel e tocados pela UI. */
enum class GameEffect { CLICK, STEP, PICK, DROP, TOGGLE, ACTIVATE, FAIL, WIN }

/**
 * Caminho previsto do Android para o programa em edição (mostrado no tabuleiro antes de executar).
 * [stops] = cada casa onde o Android chega, com o passo (tick do programa) da chegada.
 * [start] = casa inicial; [failed] = o programa termina em falha (✗ na última casa).
 */
data class PlannedPath(
    val start: Pos,
    val stops: List<Stop>,
    val failed: Boolean,
    val solved: Boolean,
    val steps: Int,
) {
    data class Stop(val pos: Pos, val step: Int)

    companion object {
        fun of(trace: Trace): PlannedPath? {
            val first = trace.snapshots.firstOrNull()?.world?.robots?.firstOrNull() ?: return null
            val stops = ArrayList<Stop>()
            var last = first.pos
            for (s in trace.snapshots) {
                val p = s.world.robots.firstOrNull()?.pos ?: continue
                if (p != last) {
                    stops += Stop(p, s.programTick)
                    last = p
                }
            }
            return PlannedPath(
                start = first.pos,
                stops = stops,
                failed = trace.outcome !is Outcome.Solved,
                solved = trace.outcome is Outcome.Solved,
                steps = trace.metrics.ticksUsed,
            )
        }
    }
}

/** Programa antes da última remoção (para "Desfazer"). */
data class UndoInfo(
    val tree: br.com.logibot.editor.EditorTree,
    val caret: br.com.logibot.editor.InsertPoint?,
    val breakpointIds: Set<Long>,
)
