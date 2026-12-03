package br.com.logibot.engine.sim

import br.com.logibot.engine.Direction
import br.com.logibot.engine.Engine
import br.com.logibot.engine.TestLevels
import br.com.logibot.engine.TestLevels.android
import br.com.logibot.engine.TestLevels.level
import br.com.logibot.engine.TestLevels.receiver
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand.GIRAR_DIR
import br.com.logibot.engine.program.ActionCommand.GIRAR_ESQ
import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.program.Call
import br.com.logibot.engine.program.Condition
import br.com.logibot.engine.program.IfElse
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.Repeat
import br.com.logibot.engine.program.RepeatUntil
import br.com.logibot.engine.world.WorldEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class SimulatorTest {

    private fun room(memory: Int = 50, energy: Int = 100) =
        level(listOf("#####", "#...#", "#####"), listOf(android(1, 1), receiver(3, 1)).joinToString(","), memorySlots = memory, energyBudget = energy)

    private val R = Act(GIRAR_DIR)
    private val L = Act(GIRAR_ESQ)

    @Test
    fun `snapshot 0 e o estado inicial e cada acao gera um snapshot`() {
        val t = Simulator.run(room(), Program.of(R, R, L))
        assertEquals(4, t.snapshots.size)
        assertEquals(3, t.metrics.ticksUsed)
        assertEquals(3, t.metrics.slotsUsed)
        assertEquals(Direction.S, t.snapshots[3].world.robots[0].dir)
        assertEquals((0..3).toList(), t.snapshots.map { it.index })
    }

    @Test
    fun `blocos de controle gastam 0 ticks`() {
        val p = Program.of(
            Repeat(3, listOf(Repeat(2, emptyList()))),
            IfElse(Condition.PILHA_VAZIA, listOf(R), listOf(L)),
            RepeatUntil(Condition.PILHA_VAZIA, listOf(L)), // já satisfeita: corpo não roda
        )
        val t = Simulator.run(room(), p)
        assertEquals(1, t.metrics.ticksUsed)
        assertEquals(Direction.S, t.finalSnapshot.world.robots[0].dir)
        assertEquals(BlockPath(0, listOf(1, 0)), t.snapshots[1].programCounter)
    }

    @Test
    fun `programCounter aponta o bloco aninhado em execucao`() {
        val p = Program.of(R, Repeat(2, listOf(R, Repeat(2, listOf(L)))))
        val pcs = Simulator.run(room(), p).snapshots.drop(1).map { it.programCounter!!.indices }
        assertEquals(
            listOf(listOf(0), listOf(1, 0), listOf(1, 1, 0), listOf(1, 1, 0), listOf(1, 0), listOf(1, 1, 0), listOf(1, 1, 0)),
            pcs,
        )
    }

    @Test
    fun `SENAO usa indices depois do ENTAO`() {
        val p = Program.of(IfElse(Condition.ESFERA_A_FRENTE, listOf(R, R), listOf(L)))
        assertEquals(BlockPath(0, listOf(0, 2)), Simulator.run(room(), p).snapshots[1].programCounter)
    }

    @Test
    fun `chamada de funcao executa o corpo e o caminho indica a funcao`() {
        val p = Program(listOf(Call(1), Call(1)), mapOf(1 to listOf(R)))
        val t = Simulator.run(room(), p)
        assertEquals(2, t.metrics.ticksUsed)
        assertEquals(3, t.metrics.slotsUsed)
        assertEquals(BlockPath(1, listOf(0)), t.snapshots[1].programCounter)
    }

    @Test
    fun `laco de controle sem acao termina em Timeout de controle`() {
        val p = Program.of(RepeatUntil(Condition.ESFERA_A_FRENTE, emptyList()))
        val o = Simulator.run(room(), p).outcome
        assertTrue(o is Outcome.Timeout && o.kind == TimeoutKind.CONTROL_STEPS, "$o")
    }

    @Test
    fun `repeticoes vazias aninhadas tambem estouram o limite de controle`() {
        var b: List<br.com.logibot.engine.program.Block> = emptyList()
        repeat(5) { b = listOf(Repeat(9, b)) } // 9^5 = 59049 passos > 10.000
        val o = Simulator.run(room(), Program(b)).outcome
        assertTrue(o is Outcome.Timeout && o.kind == TimeoutKind.CONTROL_STEPS, "$o")
    }

    @Test
    fun `mais de 1000 ticks de programa termina em Timeout`() {
        var b: List<br.com.logibot.engine.program.Block> = listOf(R)
        repeat(4) { b = listOf(Repeat(9, b)) } // 6561 ticks
        val t = Simulator.run(room(energy = 5000), Program(b))
        assertEquals(Outcome.Timeout(TimeoutKind.PROGRAM_TICKS, Engine.MAX_PROGRAM_TICKS, BlockPath(0, listOf(0, 0, 0, 0, 0))), t.outcome)
        assertEquals(Engine.MAX_PROGRAM_TICKS, t.metrics.ticksUsed)
    }

    @Test
    fun `bateria acaba antes de terminar`() {
        val t = Simulator.run(room(energy = 3), Program.of(R, R, R, R))
        assertEquals(Outcome.Failed(FailureReason.BATERIA_ESGOTADA, 3, BlockPath(0, listOf(3))), t.outcome)
    }

    @Test
    fun `terminar exatamente com a bateria em zero e permitido`() {
        val t = Simulator.run(room(energy = 2), Program.of(R, L))
        assertEquals(Outcome.Failed(FailureReason.OBJETIVO_NAO_ATINGIDO, 2, null), t.outcome)
    }

    @Test
    fun `recursao infinita estoura a memoria`() {
        val p = Program(listOf(Call(1)), mapOf(1 to listOf(Call(1))))
        val o = Simulator.run(room(), p).outcome
        assertTrue(o is Outcome.Failed && o.reason == FailureReason.MEMORIA_ESTOURADA, "$o")
    }

    @Test
    fun `recursao com acao ate profundidade 32 funciona`() {
        // F1 = GIRAR_DIR, F1 : 32 chamadas aninhadas executam 32 giros; a 33ª estoura.
        val p = Program(listOf(Call(1)), mapOf(1 to listOf(R, Call(1))))
        val t = Simulator.run(room(), p)
        assertEquals(Engine.MAX_CALL_DEPTH, t.metrics.ticksUsed)
        assertEquals(FailureReason.MEMORIA_ESTOURADA, (t.outcome as Outcome.Failed).reason)
    }

    @Test
    fun `programa maior que memorySlots falha sem executar`() {
        val t = Simulator.run(room(memory = 2), Program.of(R, R, R))
        assertEquals(Outcome.Failed(FailureReason.MEMORIA_ESTOURADA, 0, null), t.outcome)
        assertEquals(1, t.snapshots.size)
    }

    @Test
    fun `objetivo nao atingido ao terminar`() {
        assertEquals(Outcome.Failed(FailureReason.OBJETIVO_NAO_ATINGIDO, 1, null), Simulator.run(room(), Program.of(R)).outcome)
    }

    @Test
    fun `falha registra snapshot do tick e o bloco responsavel`() {
        // Em a1-01 não há esfera logo à frente do Android: PEGAR falha no tick 1.
        val pegar = Program.of(Act(br.com.logibot.engine.program.ActionCommand.PEGAR))
        val f = Simulator.run(TestLevels.act1("a1-01"), pegar)
        assertEquals(Outcome.Failed(FailureReason.NADA_PARA_PEGAR, 1, BlockPath(0, listOf(0))), f.outcome)
        assertEquals(2, f.snapshots.size)
        assertTrue(f.snapshots.last().events.single() is WorldEvent.ActionFailed)
    }

    @ParameterizedTest
    @ValueSource(strings = ["a1-01", "a1-06", "a1-07", "a1-08"])
    fun `determinismo - 100 execucoes com o mesmo hash final`(id: String) {
        val lvl = TestLevels.act1(id)
        val first = Simulator.run(lvl, lvl.referenceSolution)
        repeat(100) {
            val t = Simulator.run(lvl, lvl.referenceSolution)
            assertEquals(first.finalSnapshot.hash, t.finalSnapshot.hash)
            assertEquals(first.snapshots.map { it.hash }, t.snapshots.map { it.hash })
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["a1-01", "a1-05", "a1-06", "a1-07", "a1-08"])
    fun `scrubber - snapshot n igual a resimular n ticks do zero, para todo n`(id: String) {
        val lvl = TestLevels.act1(id)
        val trace = Simulator.run(lvl, lvl.referenceSolution)
        for (n in trace.snapshots.indices) {
            val again = Simulator.snapshotAt(lvl, lvl.referenceSolution, n)!!
            assertEquals(trace.snapshots[n], again, "snapshot $n")
        }
    }

    @Test
    fun `eventos da fase 1 incluem pegar, ativar e objetivo`() {
        val lvl = TestLevels.act1("a1-01")
        val events = Simulator.run(lvl, lvl.referenceSolution).eventLog.map { it.second }
        assertTrue(events.any { it is WorldEvent.SpherePicked })
        assertTrue(events.any { it is WorldEvent.ReceiverActivated })
        assertEquals(WorldEvent.GoalSatisfied, events.last())
    }
}
