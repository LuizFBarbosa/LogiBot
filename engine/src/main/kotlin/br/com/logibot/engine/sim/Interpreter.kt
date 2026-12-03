package br.com.logibot.engine.sim

import br.com.logibot.engine.Engine
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.program.Call
import br.com.logibot.engine.program.Condition
import br.com.logibot.engine.program.IfElse
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.Repeat
import br.com.logibot.engine.program.RepeatUntil

/**
 * Interpretador de pilha explícita. Resolve blocos de controle (REPETIR, SE, chamadas,
 * condições) com 0 ticks até achar o próximo comando de ação.
 * Proteções: [Engine.MAX_CONTROL_STEPS] passos de controle seguidos e [Engine.MAX_CALL_DEPTH] chamadas.
 */
internal class Interpreter(private val program: Program) {

    sealed interface Step {
        data class Action(val command: ActionCommand, val path: BlockPath) : Step
        data object Done : Step
        data class ControlOverflow(val path: BlockPath?) : Step
        data class StackOverflow(val path: BlockPath) : Step
    }

    private enum class Kind { SEQ, REPEAT, UNTIL, CALL }

    private class Frame(
        val blocks: List<br.com.logibot.engine.program.Block>,
        val function: Int,
        val basePath: List<Int>,
        val offset: Int,
        val kind: Kind,
        var remaining: Int = 0,
        val condition: Condition? = null,
    ) {
        var index = 0
        fun path(): BlockPath = BlockPath(function, basePath)
    }

    private val stack = ArrayList<Frame>().apply { add(Frame(program.main, 0, emptyList(), 0, Kind.SEQ)) }
    private var callDepth = 0

    fun next(evaluate: (Condition) -> Boolean): Step {
        var steps = 0
        while (true) {
            val top = stack.lastOrNull() ?: return Step.Done
            if (top.index >= top.blocks.size) {
                when (top.kind) {
                    Kind.REPEAT -> {
                        top.remaining--
                        if (top.remaining > 0) {
                            if (++steps > Engine.MAX_CONTROL_STEPS) return Step.ControlOverflow(top.path())
                            top.index = 0
                            continue
                        }
                    }
                    Kind.UNTIL -> {
                        if (++steps > Engine.MAX_CONTROL_STEPS) return Step.ControlOverflow(top.path())
                        if (!evaluate(top.condition!!)) {
                            top.index = 0
                            continue
                        }
                    }
                    Kind.CALL -> callDepth--
                    Kind.SEQ -> Unit
                }
                stack.removeAt(stack.lastIndex)
                continue
            }
            val idx = top.index++
            val indices = top.basePath + (top.offset + idx)
            val path = BlockPath(top.function, indices)
            when (val b = top.blocks[idx]) {
                is Act -> return Step.Action(b.command, path)
                is Repeat -> {
                    if (++steps > Engine.MAX_CONTROL_STEPS) return Step.ControlOverflow(path)
                    if (b.times > 0) stack.add(Frame(b.body, top.function, indices, 0, Kind.REPEAT, remaining = b.times))
                }
                is RepeatUntil -> {
                    if (++steps > Engine.MAX_CONTROL_STEPS) return Step.ControlOverflow(path)
                    if (!evaluate(b.condition)) {
                        stack.add(Frame(b.body, top.function, indices, 0, Kind.UNTIL, condition = b.condition))
                    }
                }
                is IfElse -> {
                    if (++steps > Engine.MAX_CONTROL_STEPS) return Step.ControlOverflow(path)
                    if (evaluate(b.condition)) stack.add(Frame(b.then, top.function, indices, 0, Kind.SEQ))
                    else stack.add(Frame(b.otherwise, top.function, indices, b.then.size, Kind.SEQ))
                }
                is Call -> {
                    if (++steps > Engine.MAX_CONTROL_STEPS) return Step.ControlOverflow(path)
                    if (callDepth >= Engine.MAX_CALL_DEPTH) return Step.StackOverflow(path)
                    callDepth++
                    stack.add(Frame(program.body(b.function), b.function, emptyList(), 0, Kind.CALL))
                }
            }
        }
    }
}
