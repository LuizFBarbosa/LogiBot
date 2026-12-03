package br.com.logibot.engine.sim

import br.com.logibot.engine.Engine
import br.com.logibot.engine.level.Goal
import br.com.logibot.engine.level.Level
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.world.World
import br.com.logibot.engine.world.WorldEvent
import br.com.logibot.engine.world.WorldPhases

/**
 * Simulação determinística e antecipada (eager): roda o programa inteiro e devolve o [Trace];
 * a UI só reproduz os snapshots.
 *
 * Tick: (a) o Android executa 1 comando de ação; (b) roda a fase de mundo. Num tick em que a
 * ação falha, a fase de mundo não roda e a simulação termina. Depois do programa, o mundo
 * "assenta" (até 200 ticks, sem gastar bateria) e só então a vitória é avaliada.
 */
object Simulator {

    fun run(level: Level, program: Program): Trace =
        run(level.initialWorld, level.goal, level.energyBudget, level.memorySlots, program)

    fun run(initial: World, goal: Goal, energyBudget: Int, memorySlots: Int, program: Program): Trace {
        val p = simulate(initial, goal, energyBudget, memorySlots, program, Int.MAX_VALUE)
        return Trace(p.snapshots, p.outcome!!, Metrics(program.slots, p.ticks))
    }

    /** Re-simula do zero só até o snapshot [index] (usado para provar a reversibilidade do scrubber). */
    fun snapshotAt(level: Level, program: Program, index: Int): Snapshot? =
        simulate(level.initialWorld, level.goal, level.energyBudget, level.memorySlots, program, index)
            .snapshots.getOrNull(index)

    private class Partial(val snapshots: List<Snapshot>, val outcome: Outcome?, val ticks: Int)

    private fun simulate(
        initial: World,
        goal: Goal,
        energyBudget: Int,
        memorySlots: Int,
        program: Program,
        stopAtIndex: Int,
    ): Partial {
        val snaps = ArrayList<Snapshot>()
        var world = initial
        var tick = 0
        var goalReached = goal.isSatisfied(world)
        snaps += Snapshot(0, 0, world, null, emptyList(), settling = false)

        fun end(o: Outcome?) = Partial(snaps, o, tick)

        if (program.slots > memorySlots) return end(Outcome.Failed(FailureReason.MEMORIA_ESTOURADA, 0, null))

        val robot = 0
        val interpreter = Interpreter(program)
        loop@ while (true) {
            if (snaps.size > stopAtIndex) return end(null)
            when (val step = interpreter.next { c -> Conditions.evaluate(world, robot, c) }) {
                Interpreter.Step.Done -> break@loop
                is Interpreter.Step.ControlOverflow ->
                    return end(Outcome.Timeout(TimeoutKind.CONTROL_STEPS, tick, step.path))
                is Interpreter.Step.StackOverflow ->
                    return end(Outcome.Failed(FailureReason.MEMORIA_ESTOURADA, tick, step.path))
                is Interpreter.Step.Action -> {
                    val t = tick + 1
                    if (t > Engine.MAX_PROGRAM_TICKS) return end(Outcome.Timeout(TimeoutKind.PROGRAM_TICKS, tick, step.path))
                    if (t > energyBudget) return end(Outcome.Failed(FailureReason.BATERIA_ESGOTADA, tick, step.path))
                    val events = ArrayList<WorldEvent>(4)
                    val result = Actions.apply(world, robot, step.command, events)
                    tick = t
                    val failure = result.failure
                    if (failure != null) {
                        snaps += Snapshot(snaps.size, tick, world, step.path, events, settling = false)
                        return end(Outcome.Failed(failure, tick, step.path))
                    }
                    world = WorldPhases.step(result.world, events)
                    if (!goalReached && goal.isSatisfied(world)) {
                        goalReached = true
                        events += WorldEvent.GoalSatisfied
                    }
                    snaps += Snapshot(snaps.size, tick, world, step.path, events, settling = false)
                }
            }
        }

        // Assentamento: o mundo continua até estabilizar (não conta como tick do jogador).
        for (i in 1..Engine.MAX_SETTLE_TICKS) {
            if (snaps.size > stopAtIndex) return end(null)
            val events = ArrayList<WorldEvent>(2)
            val next = WorldPhases.step(world, events)
            if (next == world) break
            world = next
            if (!goalReached && goal.isSatisfied(world)) {
                goalReached = true
                events += WorldEvent.GoalSatisfied
            }
            snaps += Snapshot(snaps.size, tick, world, null, events, settling = true)
        }
        return end(if (goal.isSatisfied(world)) Outcome.Solved else Outcome.Failed(FailureReason.OBJETIVO_NAO_ATINGIDO, tick, null))
    }
}

/** Passo rápido sem eventos/snapshots, para os solvers do :levelcheck. Mesma semântica do [Simulator]. */
object Stepper {
    /** 1 tick: ação + fase de mundo. null se a ação falhar. */
    fun tick(world: World, command: ActionCommand): World? {
        val r = Actions.apply(world, 0, command, null)
        if (r.failure != null) return null
        return WorldPhases.step(r.world, null)
    }

    /** Roda a fase de mundo até estabilizar (máx. 200 ticks). */
    fun settle(world: World): World {
        var w = world
        repeat(Engine.MAX_SETTLE_TICKS) {
            val n = WorldPhases.step(w, null)
            if (n == w) return w
            w = n
        }
        return w
    }
}
