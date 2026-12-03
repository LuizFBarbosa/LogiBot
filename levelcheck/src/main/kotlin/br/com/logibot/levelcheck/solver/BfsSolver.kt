package br.com.logibot.levelcheck.solver

import br.com.logibot.engine.Engine
import br.com.logibot.engine.level.Level
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.sim.Stepper
import br.com.logibot.engine.world.StateKey
import br.com.logibot.engine.world.World

/**
 * Solver A (seção 6.2, passo 2): BFS no espaço de estados com comandos de ação como arestas e
 * deduplicação por estado. Acha a menor sequência SEM laços/funções = menor nº de ticks global
 * e menor programa linear (slots == ticks). Prova de solubilidade.
 */
class BfsSolver(private val level: Level, private val maxStates: Int = 2_000_000) {

    sealed interface Result {
        val states: Int

        data class Solved(val actions: List<ActionCommand>, override val states: Int) : Result
        data class Unsolvable(override val states: Int) : Result
        data class LimitReached(override val states: Int) : Result
    }

    private class Node(val parent: StateKey?, val action: ActionCommand?)

    fun solve(): Result {
        val actions = level.allowedCommands.mapNotNull { it.action }
        val depthLimit = minOf(level.energyBudget, Engine.MAX_PROGRAM_TICKS)
        val start = level.initialWorld
        if (reached(start)) return Result.Solved(emptyList(), 1)

        val nodes = HashMap<StateKey, Node>()
        val startKey = start.key()
        nodes[startKey] = Node(null, null)
        var frontier: List<Pair<World, StateKey>> = listOf(start to startKey)
        var depth = 0
        while (frontier.isNotEmpty() && depth < depthLimit) {
            depth++
            val next = ArrayList<Pair<World, StateKey>>()
            for ((w, wk) in frontier) {
                for (a in actions) {
                    val n = Stepper.tick(w, a) ?: continue
                    val nk = n.key()
                    if (nk in nodes) continue
                    nodes[nk] = Node(wk, a)
                    if (reached(n)) return Result.Solved(path(nodes, nk), nodes.size)
                    if (nodes.size >= maxStates) return Result.LimitReached(nodes.size)
                    next += n to nk
                }
            }
            frontier = next
        }
        return Result.Unsolvable(nodes.size)
    }

    private fun reached(w: World): Boolean = level.goal.isSatisfied(Stepper.settle(w))

    private fun path(nodes: Map<StateKey, Node>, end: StateKey): List<ActionCommand> {
        val out = ArrayList<ActionCommand>()
        var k: StateKey? = end
        while (k != null) {
            val n = nodes.getValue(k)
            n.action?.let(out::add)
            k = n.parent
        }
        return out.reversed()
    }
}
