package br.com.logibot.data.progress

import br.com.logibot.engine.level.LevelParser
import br.com.logibot.engine.program.Program
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Fusíveis, dicas, bônus do Prever e conquistas (seções 10, 11 e 14.11). */
class RulesTest {

    private val min = 60_000L

    @Test
    fun `fusiveis regeneram 1 a cada 30 min ate 3`() {
        val p = PlayerProfile(fuses = 0, fusesUpdatedAt = 0)
        assertEquals(0 to 0L, FuseRules.current(p.fuses, p.fusesUpdatedAt, 29 * min))
        assertEquals(1, FuseRules.current(0, 0, 30 * min).first)
        assertEquals(2, FuseRules.current(0, 0, 61 * min).first)
        assertEquals(3, FuseRules.current(0, 0, 999 * min).first)
        assertEquals(29 * min, FuseRules.msUntilNext(0, 0, 1 * min))
        assertNull(FuseRules.msUntilNext(3, 0, 0))
    }

    @Test
    fun `gastar e ganhar fusiveis`() {
        val full = PlayerProfile(fuses = 3, fusesUpdatedAt = 0)
        val one = FuseRules.consume(full, 10 * min)!!
        assertEquals(2, one.fuses)
        assertEquals(10 * min, one.fusesUpdatedAt) // regeneração começa agora
        assertNull(FuseRules.consume(PlayerProfile(fuses = 0, fusesUpdatedAt = 10 * min), 11 * min))
        assertEquals(3, FuseRules.reward(one, 10 * min).fuses)
        assertEquals(3, FuseRules.reward(full, 0).fuses) // não passa de 3
    }

    @Test
    fun `liberacao das dicas`() {
        val r = HintRules
        assertEquals(HintRules.Availability.FREE, r.availability(1, 0, false, false))
        assertEquals(HintRules.Availability.LOCKED, r.availability(2, 0, false, false))
        assertEquals(HintRules.Availability.FREE, r.availability(2, 1, false, false))
        assertEquals(HintRules.Availability.FREE, r.availability(2, 0, true, false))
        assertEquals(HintRules.Availability.LOCKED, r.availability(3, 1, true, false))
        assertEquals(HintRules.Availability.NEEDS_FUSE, r.availability(3, 2, false, false))
        assertEquals(HintRules.Availability.FREE, r.availability(3, 0, false, true))
    }

    @Test
    fun `bonus do Prever soma 10 a Luz exibida e sobrevive a nova vitoria`() {
        val claimed = LevelProgress("a1-01", false, 0, 0, 0, 0, null, "h", predictionBonusClaimed = true, completedAt = null)
        assertEquals(0, ProgressRules.displayLuz(claimed)) // ainda não resolvida
        val solved = ProgressRules.merge(claimed, SolveResult("a1-01", "h", Program.EMPTY, 6, 6, 100, 3), 1)
        assertTrue(solved.predictionBonusClaimed)
        assertEquals(110, ProgressRules.displayLuz(solved))
        val otherVersion = ProgressRules.merge(solved, SolveResult("a1-01", "h2", Program.EMPTY, 6, 6, 100, 3), 2)
        assertFalse(otherVersion.predictionBonusClaimed)
    }

    @Test
    fun `conquistas`() {
        val dir = File(System.getProperty("logibot.assetsDir") ?: "../app/src/main/assets", "levels")
        val levels = dir.walkTopDown().filter { it.extension == "json" }.map { LevelParser.parse(it.readText()) }.toList()
        fun done(id: String, stars: Int, hints: Int = 0) =
            id to LevelProgress(id, true, stars, 100, 1, 1, null, "h", hintMaxUsed = hints, completedAt = 0)

        assertTrue(AchievementRules.earned(levels, emptyMap(), PlayerProfile()).isEmpty())
        val first = AchievementRules.earned(levels, mapOf(done("a1-01", 2)), PlayerProfile())
        assertEquals(setOf(Achievement.PRIMEIRA_FAISCA), first)

        val ch1 = levels.filter { it.chapter == 1 }.associate { done(it.id, 3) }
        val e = AchievementRules.earned(levels, ch1, PlayerProfile(brainLevel = 1, intuitionStreak = 3))
        assertTrue(e.containsAll(listOf(Achievement.CAPITULO_1, Achievement.SEM_DICAS, Achievement.CINCO_PERFEITAS, Achievement.MODULO_EVOLUIDO, Achievement.INTUICAO)))
        assertFalse(Achievement.CAPITULO_2 in e)

        val withHint = ch1 + done("a1-03", 3, hints = 1)
        assertFalse(Achievement.SEM_DICAS in AchievementRules.earned(levels, withHint, PlayerProfile()))

        val all = levels.associate { done(it.id, 3) }
        assertTrue(Achievement.CEREBRO_COMPLETO in AchievementRules.earned(levels, all, PlayerProfile()))
    }
}
