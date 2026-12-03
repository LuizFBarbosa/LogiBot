package br.com.logibot.levelcheck

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class LevelCheckerTest {

    private val analyzer = LevelAnalyzer(timeoutMs = 30_000, determinismRuns = 3)

    private fun writeLevel(assets: File, id: String, json: String) {
        File(assets, "levels/ch1").mkdirs()
        File(assets, "levels/ch1/$id.json").writeText(json)
    }

    private val good = Fixtures.json("g1", Fixtures.CORRIDOR_11, Fixtures.CORRIDOR_ENTITIES,
        """["PEGAR",{"op":"REPETIR","n":9,"body":["ANDAR"]},"SOLTAR"]""", 4, 11, 8, teaches = listOf("loop"))

    @Test
    fun `assets sem fases passa e gera lock vazio`(@TempDir dir: File) {
        File(dir, "levels").mkdirs()
        val r = LevelChecker(dir, analyzer).run()
        assertTrue(r.ok)
        assertEquals(0, r.lock.levels.size)
        assertTrue(r.toMarkdown().contains("fases: 0"))
    }

    @Test
    fun `diretorio inexistente falha`(@TempDir dir: File) {
        assertFalse(LevelChecker(File(dir, "nada"), analyzer).run().ok)
    }

    @Test
    fun `fase valida entra no lock com hash e par declarado`(@TempDir dir: File) {
        writeLevel(dir, "g1", good)
        val r = LevelChecker(dir, analyzer).run()
        assertEquals(emptyList<String>(), r.errors)
        val e = r.lock.levels.single()
        assertEquals("g1", e.id)
        assertEquals(4, e.parSlots)
        assertEquals(11, e.parTicks)
        assertEquals(16, e.hash.length)
        assertEquals(r.lock, LevelLock.parse(r.lock.toJson()))
    }

    @Test
    fun `nome de arquivo diferente do id e JSON invalido sao erros`(@TempDir dir: File) {
        writeLevel(dir, "outro", good)
        writeLevel(dir, "quebrada", "{ nao e json")
        val errors = LevelChecker(dir, analyzer).run().errors
        assertTrue(errors.any { it.contains("deve se chamar g1.json") }, "$errors")
        assertTrue(errors.any { it.startsWith("ch1/quebrada.json: JSON inválido") }, "$errors")
    }

    @Test
    fun `terminal que depende de fase inexistente e erro`(@TempDir dir: File) {
        writeLevel(dir, "g1", good)
        File(dir, "chapters").mkdirs()
        File(dir, "chapters/ch1.json").writeText(
            """{"chapter":1,"title":{"pt":"F","en":"S"},"brainModule":"bulb","terminals":[
               {"id":"t","unlock":{"type":"levelCompleted","levelId":"zz-99"},"text":{"pt":"a","en":"b"}}]}""",
        )
        val errors = LevelChecker(dir, analyzer).run().errors
        assertTrue(errors.single().contains("'zz-99'"), "$errors")
    }

    @Test
    fun `lock detecta mudanca de conteudo`(@TempDir dir: File) {
        writeLevel(dir, "g1", good)
        val before = LevelChecker(dir, analyzer).run().lock
        writeLevel(dir, "g1", good.replace("\"energyBudget\": 100", "\"energyBudget\": 90"))
        val after = LevelChecker(dir, analyzer).run().lock
        assertEquals(1, after.diff(before).size)
    }

    @Test
    fun `assets reais - 54 fases carregam, referencias resolvem no par e o lock esta em dia`() {
        // A análise completa (solvers + portões) roda em :levelcheck:verifyLevels; aqui só o essencial, rápido.
        val assets = Fixtures.assetsDir()
        val lock = LevelLock.parse(File(assets, "levels.lock.json").readText())
        val files = File(assets, "levels").walkTopDown().filter { it.isFile && it.extension == "json" }.toList()
        assertEquals(54, files.size)
        for (f in files) {
            val text = f.readText()
            val l = br.com.logibot.engine.level.LevelParser.parse(text)
            val e = lock.levels.single { it.id == l.id }
            assertEquals(br.com.logibot.engine.level.LevelHash.of(text), e.hash, l.id)
            assertEquals(l.parSlots to l.parTicks, e.parSlots to e.parTicks, l.id)
            val t = br.com.logibot.engine.sim.Simulator.run(l, l.referenceSolution)
            assertEquals(br.com.logibot.engine.sim.Outcome.Solved, t.outcome, l.id)
            assertEquals(l.parSlots to l.parTicks, t.metrics.slotsUsed to t.metrics.ticksUsed, l.id)
            assertEquals(emptyList<String>(), HintLinter.lint(l), l.id)
        }
    }
}
