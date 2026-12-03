package br.com.logibot.data.progress

import br.com.logibot.engine.level.LevelParser
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.Program
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class ProgressRulesTest {

    private val p1 = Program.of(Act(ActionCommand.ANDAR))
    private val p2 = Program.of(Act(ActionCommand.PEGAR))

    private fun result(luz: Int, ticks: Int, slots: Int = 6, stars: Int = 1, hash: String = "h1", program: Program = p1) =
        SolveResult("a1-01", hash, program, slots, ticks, luz, stars)

    @Test
    fun `primeira vitoria grava tudo e a data`() {
        val m = ProgressRules.merge(null, result(93, 6, stars = 2), now = 1000)
        assertTrue(m.completed)
        assertEquals(93, m.bestLuz)
        assertEquals(2, m.stars)
        assertEquals(p1, m.bestSolution)
        assertEquals(1000L, m.completedAt)
    }

    @Test
    fun `melhor = maior Luz, desempate por menos ticks`() {
        val prev = ProgressRules.merge(null, result(93, 9), 1)
        assertTrue(ProgressRules.isBetter(result(95, 20), prev))
        assertFalse(ProgressRules.isBetter(result(90, 1), prev))
        assertTrue(ProgressRules.isBetter(result(93, 8), prev))
        assertFalse(ProgressRules.isBetter(result(93, 9), prev))
        assertTrue(ProgressRules.isBetter(result(93, 9, slots = 5), prev))
    }

    @Test
    fun `resultado pior mantem o recorde mas estrelas sao o maximo e a data fica`() {
        val prev = ProgressRules.merge(null, result(93, 6, stars = 1, program = p1), 100)
        val m = ProgressRules.merge(prev, result(90, 9, stars = 2, program = p2), 200)
        assertEquals(93, m.bestLuz)
        assertEquals(p1, m.bestSolution)
        assertEquals(2, m.stars)
        assertEquals(100L, m.completedAt)
    }

    @Test
    fun `fase alterada (hash diferente) substitui os recordes antigos`() {
        val prev = ProgressRules.merge(null, result(100, 6, stars = 3), 100).copy(predictionBonusClaimed = true)
        val m = ProgressRules.merge(prev, result(80, 9, stars = 1, hash = "h2", program = p2), 200)
        assertEquals(80, m.bestLuz)
        assertEquals(1, m.stars)
        assertEquals("h2", m.levelHash)
        assertEquals(p2, m.bestSolution)
        assertFalse(m.predictionBonusClaimed)
        assertEquals(100L, m.completedAt)
    }

    @Test
    fun `brilho do capitulo considera o maximo 110 nas fases com Prever`() {
        val assets = File(System.getProperty("logibot.assetsDir") ?: "../app/src/main/assets", "levels/ch1")
        val levels = assets.listFiles()!!.map { LevelParser.parse(it.readText()) }
        assertEquals(0.0, ProgressRules.chapterBrilho(levels, emptyMap())[1])

        // todas resolvidas com Luz 100: 800 / 820 (a1-01 e a1-07 têm Prever)
        val all100 = levels.associate { it.id to ProgressRules.merge(null, SolveResult(it.id, "h", p1, 1, 1, 100, 3), 0) }
        val b = ProgressRules.chapterBrilho(levels, all100)[1]!!
        assertEquals(800.0 / 820.0, b, 1e-12)
        assertEquals(1, ProgressRules.brainLevel(mapOf(1 to b)))
        assertEquals(800, ProgressRules.totalLuz(all100.values))

        // todas com o mínimo (50): 400/820 < 0,60 -> módulo não evolui
        val all50 = levels.associate { it.id to ProgressRules.merge(null, SolveResult(it.id, "h", p1, 9, 9, 50, 1), 0) }
        assertEquals(0, ProgressRules.brainLevel(ProgressRules.chapterBrilho(levels, all50)))
    }
}
