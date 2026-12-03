package br.com.logibot.engine.sim

import br.com.logibot.engine.Pos
import br.com.logibot.engine.TestLevels
import br.com.logibot.engine.level.LevelFormatException
import br.com.logibot.engine.level.LevelParser
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand.ACIONAR
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.GIRAR_DIR
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.ActionCommand.SOLTAR
import br.com.logibot.engine.program.Condition
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.world.MachinePhase
import br.com.logibot.engine.world.WorldEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/** Elementos dos Atos 2 e 3: alavanca, lâmpada, porta, portas lógicas, válvula/cano/tanque e cores. */
class ElementsTest {

    private fun level(tiles: List<String>, entities: String, goal: List<String>) =
        LevelParser.parse(TestLevels.json(tiles, entities, goal))

    private fun run(tiles: List<String>, entities: String, goal: List<String>, vararg cmds: br.com.logibot.engine.program.ActionCommand) =
        Simulator.run(level(tiles, entities, goal), Program(cmds.map { Act(it) }))

    private val corridor = listOf("######", "......", "######")

    @Test
    fun `alavanca acende a lampada no mesmo tick`() {
        val t = run(
            corridor,
            """{"type":"android","x":0,"y":1,"dir":"E"},{"type":"lever","x":1,"y":1,"id":"l1"},{"type":"lamp","x":5,"y":1,"id":"k1","input":"l1"}""",
            listOf("k1"), ACIONAR,
        )
        assertEquals(Outcome.Solved, t.outcome)
        assertTrue(t.snapshots[1].world.lamps.single().on)
        assertTrue(t.snapshots[1].events.contains(WorldEvent.Toggled("l1", true)))
        assertTrue(t.snapshots[1].events.contains(WorldEvent.Activated("k1")))
    }

    @Test
    fun `porta fechada bloqueia e abre com o sinal`() {
        val tiles = listOf("#.####", "......", "######")
        val ents = """{"type":"android","x":1,"y":1,"dir":"N"},{"type":"lever","x":1,"y":0,"id":"l1"},
            {"type":"door","x":2,"y":1,"id":"d1","input":"l1"},{"type":"receiver","x":5,"y":1,"id":"r1"}"""
        val blocked = run(tiles, ents, listOf("r1"), GIRAR_DIR, ANDAR)
        assertEquals(FailureReason.BLOQUEADO, (blocked.outcome as Outcome.Failed).reason)
        val passed = run(tiles, ents, listOf("r1"), ACIONAR, GIRAR_DIR, ANDAR, ANDAR)
        assertEquals(Pos(3, 1), passed.finalSnapshot.world.robots[0].pos)
        assertTrue(passed.snapshots[1].world.doors.single().open)
    }

    @Test
    fun `porta nao fecha com o Android em cima`() {
        val tiles = listOf("#.####", "......", "######")
        val ents = """{"type":"android","x":3,"y":1,"dir":"W"},{"type":"lever","x":1,"y":0,"id":"l1"},
            {"type":"door","x":2,"y":1,"id":"d1","input":"l1"},{"type":"receiver","x":5,"y":1,"id":"r1"}"""
        val w = level(tiles, ents, listOf("r1")).initialWorld
        assertFalse(w.doors.single().open)
        // porta aberta com o Android em cima e sinal falso: continua aberta
        val onDoor = w.copy(robots = listOf(w.robots[0].copy(pos = Pos(2, 1))), doors = w.doors.map { it.copy(open = true) })
        assertTrue(MachinePhase.step(onDoor, null).doors.single().open)
        // quando ele sai, fecha
        val left = onDoor.copy(robots = listOf(w.robots[0]))
        assertFalse(MachinePhase.step(left, null).doors.single().open)
    }

    @ParameterizedTest(name = "a={0} b={1}: AND={2} OR={3} NOT(a)={4}")
    @CsvSource("false,false,false,false,true", "true,false,false,true,false", "false,true,false,true,true", "true,true,true,true,false")
    fun `tabela verdade das portas logicas`(a: Boolean, b: Boolean, and: Boolean, or: Boolean, not: Boolean) {
        val tiles = listOf("########", "........", "########")
        val ents = """{"type":"android","x":0,"y":1,"dir":"E"},
            {"type":"lever","x":1,"y":1,"id":"a","on":$a},{"type":"lever","x":2,"y":1,"id":"b","on":$b},
            {"type":"gate","x":3,"y":1,"id":"and","op":"AND","inputs":["a","b"]},
            {"type":"gate","x":4,"y":1,"id":"or","op":"OR","inputs":["a","b"]},
            {"type":"gate","x":5,"y":1,"id":"not","op":"NOT","inputs":["a"]},
            {"type":"lamp","x":6,"y":1,"id":"k","input":"and"}"""
        val w = level(tiles, ents, listOf("k")).initialWorld
        assertEquals(and, w.signal("and"))
        assertEquals(or, w.signal("or"))
        assertEquals(not, w.signal("not"))
        assertEquals(and, w.lamps.single().on) // estado inicial já reflete os sinais
    }

    @Test
    fun `valvula enche o cano 1 celula por tick e o tanque cheio e objetivo`() {
        val tiles = listOf("######", "......", "######")
        val ents = """{"type":"android","x":0,"y":1,"dir":"E"},{"type":"valve","x":1,"y":1,"id":"v1"},
            {"type":"pipe","id":"p1","valve":"v1","path":[[1,2],[2,2],[3,2],[4,2]]},
            {"type":"tank","x":5,"y":1,"id":"t1","pipe":"p1"}"""
        val t = run(tiles, ents, listOf("t1"), ACIONAR)
        assertEquals(Outcome.Solved, t.outcome) // enche durante o assentamento
        assertEquals(1, t.snapshots[1].world.pipes.single().filled)
        assertEquals(4, t.finalSnapshot.world.pipes.single().filled)
        assertEquals(1 + 3, t.snapshots.lastIndex) // 1 tick + 3 de assentamento
    }

    @Test
    fun `sensor CANO_CHEIO`() {
        val tiles = listOf("######", "......", "######")
        val ents = """{"type":"android","x":2,"y":1,"dir":"E"},{"type":"valve","x":1,"y":1,"id":"v1","open":true},
            {"type":"pipe","id":"p1","valve":"v1","path":[[3,1]]},{"type":"tank","x":5,"y":1,"id":"t1","pipe":"p1"}"""
        val w0 = level(tiles, ents, listOf("t1")).initialWorld
        assertFalse(Conditions.evaluate(w0, 0, Condition.CANO_CHEIO))
        val w1 = br.com.logibot.engine.world.WorldPhases.step(w0, null)
        assertTrue(Conditions.evaluate(w1, 0, Condition.CANO_CHEIO))
    }

    @Test
    fun `receptor colorido so aceita a sua cor`() {
        val ok = """{"type":"android","x":0,"y":1,"dir":"E"},{"type":"sphere","x":1,"y":1,"color":"vermelho"},{"type":"receiver","x":2,"y":1,"id":"r1","color":"red"}"""
        val bad = ok.replace("\"vermelho\"", "\"azul\"")
        assertEquals(Outcome.Solved, run(corridor, ok, listOf("r1"), PEGAR, ANDAR, SOLTAR).outcome)
        val t = run(corridor, bad, listOf("r1"), PEGAR, ANDAR, SOLTAR)
        assertEquals(FailureReason.COR_ERRADA, (t.outcome as Outcome.Failed).reason)
        val w = level(corridor, ok, listOf("r1")).initialWorld
        assertTrue(Conditions.evaluate(w.copy(robots = listOf(w.robots[0])), 0, Condition.COR_VERMELHO))
    }

    @Test
    fun `validacao de ligacoes, ciclos e canos`() {
        val base = """{"type":"android","x":0,"y":1,"dir":"E"},{"type":"receiver","x":5,"y":1,"id":"r1"}"""
        val cycle = "$base,{\"type\":\"gate\",\"x\":1,\"y\":1,\"id\":\"g1\",\"op\":\"OR\",\"inputs\":[\"g2\",\"r1\"]},{\"type\":\"gate\",\"x\":2,\"y\":1,\"id\":\"g2\",\"op\":\"NOT\",\"inputs\":[\"g1\"]}"
        assertTrue(assertThrows<LevelFormatException> { level(corridor, cycle, listOf("r1")) }.errors.any { "ciclo" in it })
        val unknown = "$base,{\"type\":\"lamp\",\"x\":2,\"y\":1,\"id\":\"k\",\"input\":\"nada\"}"
        assertTrue(assertThrows<LevelFormatException> { level(corridor, unknown, listOf("r1")) }.errors.any { "não é um sinal" in it })
        val gap = "$base,{\"type\":\"valve\",\"x\":1,\"y\":1,\"id\":\"v\"},{\"type\":\"pipe\",\"id\":\"p\",\"valve\":\"v\",\"path\":[[1,2],[3,2]]}"
        assertTrue(assertThrows<LevelFormatException> { level(corridor, gap, listOf("r1")) }.errors.any { "vizinhas" in it })
    }
}
