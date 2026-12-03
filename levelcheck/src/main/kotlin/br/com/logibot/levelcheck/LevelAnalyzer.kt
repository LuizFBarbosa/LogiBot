package br.com.logibot.levelcheck

import br.com.logibot.engine.level.Level
import br.com.logibot.engine.program.CommandType
import br.com.logibot.engine.program.Concept
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.ProgramText
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.engine.sim.Simulator
import br.com.logibot.levelcheck.solver.BfsSolver
import br.com.logibot.levelcheck.solver.ProgramSynthesizer

/** Resultado da verificação de uma fase (uma linha do relatório). */
data class LevelReport(
    val id: String,
    val file: String,
    val hash: String,
    val declaredSlots: Int,
    val declaredTicks: Int,
    val refSlots: Int?,
    val refTicks: Int?,
    val solverSlots: Int?,
    val solverTicks: Int?,
    val solverProgram: Program?,
    val bfsTicks: Int?,
    val minimalProven: Boolean,
    val gate: String,
    val millis: Long,
    val errors: List<String>,
    val warnings: List<String>,
) {
    val ok: Boolean get() = errors.isEmpty()
}

/**
 * Passos 1–6 da seção 6.2 para uma fase, com as regras A.7 (par = menos slots, desempate ticks)
 * e A.10 (o solver é a autoridade, mas não reescreve o JSON sozinho).
 */
class LevelAnalyzer(
    private val timeoutMs: Long = 60_000,
    private val determinismRuns: Int = 100,
    /** Tempo da busca limitada com funções/condicionais (não é prova de minimalidade). */
    private val extendedTimeoutMs: Long = 8_000,
) {
    fun analyze(level: Level, file: String, hash: String): LevelReport {
        val t0 = System.currentTimeMillis()
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        // 1. Referência
        val ref = Simulator.run(level, level.referenceSolution)
        val refSolved = ref.outcome == Outcome.Solved
        if (!refSolved) errors += "referenceSolution não resolve a fase: ${ref.outcome}"
        if (refSolved && (ref.metrics.slotsUsed != level.parSlots || ref.metrics.ticksUsed != level.parTicks)) {
            errors += "referenceSolution usa ${ref.metrics.slotsUsed} slots/${ref.metrics.ticksUsed} ticks, " +
                "mas o par declarado é ${level.parSlots}/${level.parTicks}"
        }

        // 6. Determinismo
        if (refSolved) {
            val h = ref.finalSnapshot.hash
            for (i in 2..determinismRuns) {
                val r = Simulator.run(level, level.referenceSolution)
                if (r.finalSnapshot.hash != h || r.outcome != ref.outcome || r.snapshots.size != ref.snapshots.size) {
                    errors += "simulação não determinística (execução $i divergiu)"
                    break
                }
            }
        }

        // 2. Solver A (BFS, só ações)
        val bfs = BfsSolver(level).solve()
        val bfsTicks = (bfs as? BfsSolver.Result.Solved)?.actions?.size
        when (bfs) {
            is BfsSolver.Result.Solved -> if (bfs.actions.isEmpty()) warnings += "fase resolvível com 0 comandos"
            is BfsSolver.Result.Unsolvable -> errors += "fase insolúvel: BFS esgotou ${bfs.states} estados dentro da bateria"
            is BfsSolver.Result.LimitReached -> warnings += "BFS atingiu o limite de ${bfs.states} estados"
        }

        // 3. Solver B (síntese com laços)
        val allowLoops = CommandType.REPETIR in level.allowedCommands
        val allowFunctions = level.allowedCommands.any { Concept.FUNCTION in it.concepts }
        val allowConditionals = level.allowedCommands.any { Concept.CONDITIONAL in it.concepts }
        // Com funções/condicionais a síntese é limitada (F1 curta, ramos de 1 ação): não prova o mínimo.
        val grammarComplete = !allowFunctions && !allowConditionals
        val initial = if (refSolved && ref.metrics.slotsUsed <= level.memorySlots) {
            ProgramSynthesizer.Solution(level.referenceSolution, ref.metrics.slotsUsed, ref.metrics.ticksUsed)
        } else null
        val synth = if (grammarComplete) {
            ProgramSynthesizer(level, allowLoops, timeoutMs).search(level.memorySlots, initial)
        } else {
            ProgramSynthesizer(level, allowLoops, extendedTimeoutMs, allowConditionals, allowFunctions)
                .search(level.memorySlots, initial)
        }
        if (!synth.exhaustive && grammarComplete) warnings += "Solver B atingiu o tempo limite (${timeoutMs / 1000}s); par não provado"
        val best = synth.best
        val minimalProven = synth.exhaustive && grammarComplete
        if (best == null) {
            if (bfs is BfsSolver.Result.Solved) errors += "nenhum programa cabe em memorySlots=${level.memorySlots}"
        } else {
            val cmp = compareValues(best.slots, level.parSlots).takeIf { it != 0 } ?: compareValues(best.ticks, level.parTicks)
            if (cmp < 0) {
                warnings += "PAR MENOR ENCONTRADO (aguardando aprovação, JSON não alterado): ${best.slots} slots/${best.ticks} ticks " +
                    "com `${ProgramText.format(best.program)}` — declarado ${level.parSlots}/${level.parTicks}"
            } else if (cmp > 0) {
                errors += "par declarado ${level.parSlots}/${level.parTicks} inalcançável: o melhor programa encontrado usa " +
                    "${best.slots}/${best.ticks} (`${ProgramText.format(best.program)}`) — referenceSolution errada?"
            }
        }

        // 4. Portão de conceito
        val gateNotes = mutableListOf<String>()
        for (concept in level.gatedConcepts) {
            val remaining = level.allowedCommands.filter { concept !in it.concepts }.toSet()
            if (remaining.all { it.action != null }) {
                when (bfs) {
                    is BfsSolver.Result.Solved ->
                        if (bfs.actions.size <= level.memorySlots) {
                            errors += "portão '${concept.jsonName}' violado: resolve sem o conceito com ${bfs.actions.size} slots: " +
                                bfs.actions.joinToString(", ")
                        } else gateNotes += "${concept.jsonName} ✓ (sem: ${bfs.actions.size} > ${level.memorySlots})"
                    is BfsSolver.Result.Unsolvable -> gateNotes += "${concept.jsonName} ✓ (sem: insolúvel)"
                    is BfsSolver.Result.LimitReached -> errors += "portão '${concept.jsonName}' inconclusivo (limite do BFS)"
                }
            } else {
                val restricted = level.copy(allowedCommands = remaining)
                // A prova só vale se o que sobra for ações + REPETIR (busca exaustiva).
                val provable = remaining.all { it.action != null || it == CommandType.REPETIR }
                val g = ProgramSynthesizer(
                    restricted, CommandType.REPETIR in remaining, timeoutMs,
                    allowConditionals = remaining.any { Concept.CONDITIONAL in it.concepts },
                    allowFunctions = remaining.any { Concept.FUNCTION in it.concepts },
                ).search(level.memorySlots, null, stopAtFirst = true)
                when {
                    g.best != null -> errors += "portão '${concept.jsonName}' violado: `${ProgramText.format(g.best.program)}`"
                    !g.exhaustive || !provable -> errors += "portão '${concept.jsonName}' inconclusivo (gramática restante não é só ações + REPETIR, ou tempo limite)"
                    else -> gateNotes += "${concept.jsonName} ✓ (sem ${concept.jsonName}: nada cabe em ${level.memorySlots})"
                }
            }
        }

        // 5. Alertas
        if (level.memorySlots > 2 * level.parSlots) {
            warnings += "folga excessiva: memorySlots=${level.memorySlots} > 2×parSlots=${2 * level.parSlots}"
        }

        // Linter de dicas (seção 10)
        errors += HintLinter.lint(level)

        return LevelReport(
            id = level.id, file = file, hash = hash,
            declaredSlots = level.parSlots, declaredTicks = level.parTicks,
            refSlots = ref.metrics.slotsUsed.takeIf { refSolved }, refTicks = ref.metrics.ticksUsed.takeIf { refSolved },
            solverSlots = best?.slots, solverTicks = best?.ticks, solverProgram = best?.program,
            bfsTicks = bfsTicks, minimalProven = minimalProven,
            gate = gateNotes.joinToString("; ").ifEmpty { "—" },
            millis = System.currentTimeMillis() - t0,
            errors = errors, warnings = warnings,
        )
    }
}
