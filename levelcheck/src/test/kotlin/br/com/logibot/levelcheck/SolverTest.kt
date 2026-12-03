package br.com.logibot.levelcheck

import br.com.logibot.engine.program.ProgramText
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.engine.sim.Simulator
import br.com.logibot.levelcheck.solver.BfsSolver
import br.com.logibot.levelcheck.solver.ProgramSynthesizer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SolverTest {

    private val analyzer = LevelAnalyzer(timeoutMs = 60_000, determinismRuns = 5)

    @Test
    fun `fase conhecida - corredor longo tem par 4 slots, 11 ticks, provado`() {
        val lvl = Fixtures.level(
            Fixtures.json("corr", Fixtures.CORRIDOR_11, Fixtures.CORRIDOR_ENTITIES,
                """["PEGAR",{"op":"REPETIR","n":9,"body":["ANDAR"]},"SOLTAR"]""", 4, 11, 8,
                allowed = listOf("ANDAR", "PEGAR", "SOLTAR", "REPETIR"), teaches = listOf("loop")),
        )
        val r = analyzer.analyze(lvl, "corr.json", "h")
        assertEquals(emptyList<String>(), r.errors)
        assertEquals(4, r.solverSlots)
        assertEquals(11, r.solverTicks)
        assertEquals(11, r.bfsTicks)
        assertTrue(r.minimalProven)
        assertTrue(r.gate.startsWith("loop ✓"), r.gate)
    }

    @Test
    fun `BFS acha a menor sequencia de acoes`() {
        val bfs = BfsSolver(Fixtures.act1("a1-03")).solve() as BfsSolver.Result.Solved
        assertEquals(9, bfs.actions.size)
    }

    @Test
    fun `Solver B descobre o laco aninhado quando a referencia e pior (regra A7 e A10)`() {
        // a1-06 com a referência "3 laços" (12 slots, 18 ticks) declarada como par.
        val a106 = java.io.File(Fixtures.assetsDir(), "levels/ch1/a1-06.json").readText()
        val threeLoops = """["PEGAR",{"op":"REPETIR","n":4,"body":["ANDAR"]},"SOLTAR","GIRAR_DIR","GIRAR_DIR",""" +
            """{"op":"REPETIR","n":4,"body":["ANDAR"]},"PEGAR",{"op":"REPETIR","n":4,"body":["ANDAR"]},"SOLTAR"]"""
        val json = a106
            .replace(Regex(""""referenceSolution": \[.*\],"""), Regex.escapeReplacement("\"referenceSolution\": $threeLoops,"))
            .replace("\"parSlots\": 9, \"parTicks\": 24", "\"parSlots\": 12, \"parTicks\": 18")
        val lvl = Fixtures.level(json)
        assertEquals(Outcome.Solved, Simulator.run(lvl, lvl.referenceSolution).outcome)

        // Limite inicial de 12 slots deixa a busca bem maior (~45 s sozinha); com o build paralelo
        // a CPU é dividida, então este teste usa um orçamento próprio, folgado.
        val r = LevelAnalyzer(timeoutMs = 300_000, determinismRuns = 1).analyze(lvl, "a1-06.json", "h")
        assertEquals(emptyList<String>(), r.errors)
        assertEquals(9, r.solverSlots)
        assertEquals(24, r.solverTicks) // menos slots vence, mesmo com mais ticks
        assertTrue(r.warnings.any { it.startsWith("PAR MENOR ENCONTRADO") }, "${r.warnings}")
        assertTrue(r.minimalProven)
    }

    @Test
    fun `portao de conceito detecta fase que da para trapacear sem laco`() {
        val lvl = Fixtures.level(
            Fixtures.json("cheat", listOf("######", "......", "######"),
                """{"type":"android","x":0,"y":1,"dir":"E"},{"type":"sphere","x":1,"y":1},{"type":"receiver","x":5,"y":1,"id":"r1"}""",
                """["PEGAR",{"op":"REPETIR","n":4,"body":["ANDAR"]},"SOLTAR"]""", 4, 6, 8, teaches = listOf("loop")),
        )
        val r = analyzer.analyze(lvl, "cheat.json", "h")
        val e = r.errors.single { it.startsWith("portão 'loop' violado") }
        assertTrue(e.contains("PEGAR, ANDAR, ANDAR, ANDAR, ANDAR, SOLTAR"), e)
    }

    @Test
    fun `fase insoluvel falha`() {
        val lvl = Fixtures.level(
            Fixtures.json("wall", listOf("######", "...#..", "######"),
                """{"type":"android","x":0,"y":1,"dir":"E"},{"type":"sphere","x":1,"y":1},{"type":"receiver","x":5,"y":1,"id":"r1"}""",
                """["PEGAR","ANDAR","SOLTAR"]""", 3, 3, 8),
        )
        val r = analyzer.analyze(lvl, "wall.json", "h")
        assertTrue(r.errors.any { it.startsWith("referenceSolution não resolve") }, "${r.errors}")
        assertTrue(r.errors.any { it.startsWith("fase insolúvel") }, "${r.errors}")
    }

    @Test
    fun `par declarado menor que o possivel falha o build`() {
        val lvl = Fixtures.level(
            Fixtures.json("lie", Fixtures.CORRIDOR_11, Fixtures.CORRIDOR_ENTITIES,
                """["PEGAR",{"op":"REPETIR","n":9,"body":["ANDAR"]},"SOLTAR"]""", 3, 11, 8),
        )
        val r = analyzer.analyze(lvl, "lie.json", "h")
        assertTrue(r.errors.any { it.contains("referenceSolution usa 4 slots/11 ticks") }, "${r.errors}")
        assertTrue(r.errors.any { it.contains("par declarado 3/11 inalcançável") }, "${r.errors}")
    }

    @Test
    fun `sintese respeita o limite de slots`() {
        val lvl = Fixtures.act1("a1-05")
        val res = ProgramSynthesizer(lvl, allowLoops = true, timeoutMs = 30_000).search(lvl.memorySlots)
        val best = res.best!!
        assertEquals(7, best.slots)
        assertEquals(14, best.ticks)
        assertEquals(Outcome.Solved, Simulator.run(lvl, best.program).outcome, ProgramText.format(best.program))
    }
}
