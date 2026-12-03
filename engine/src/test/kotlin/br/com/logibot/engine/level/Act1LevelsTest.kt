package br.com.logibot.engine.level

import br.com.logibot.engine.Pos
import br.com.logibot.engine.TestLevels
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.engine.sim.Simulator
import br.com.logibot.engine.world.SphereStatus
import br.com.logibot.engine.world.WorldEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class Act1LevelsTest {

    companion object {
        @JvmStatic
        fun ids() = TestLevels.ACT1_IDS
    }

    @ParameterizedTest
    @MethodSource("ids")
    fun `referencia resolve com o par declarado`(id: String) {
        val lvl = TestLevels.act1(id)
        val t = Simulator.run(lvl, lvl.referenceSolution)
        assertEquals(Outcome.Solved, t.outcome)
        assertEquals(lvl.parSlots, t.metrics.slotsUsed)
        assertEquals(lvl.parTicks, t.metrics.ticksUsed)
    }

    @Test
    fun `a1-07 - a esfera passa pelos tiles do trilho nesta ordem`() {
        val lvl = TestLevels.act1("a1-07")
        val trace = Simulator.run(lvl, lvl.referenceSolution)

        // Posições distintas ocupadas pela esfera 0 a partir do momento em que é solta.
        val positions = trace.snapshots
            .mapNotNull { s -> s.world.spheres[0].takeIf { it.status != SphereStatus.CARRIED }?.pos }
            .distinct()
            .dropWhile { it != Pos(3, 1) }
        assertEquals(listOf(Pos(3, 1), Pos(4, 1), Pos(4, 2), Pos(4, 3), Pos(5, 3), Pos(6, 3)), positions)

        // A esfera é solta em (2,1) e já rola no mesmo tick (regra A.4); o resto é assentamento.
        val drop = trace.snapshots.first { s -> s.events.any { it is WorldEvent.SphereDropped } }
        assertEquals(3, drop.index)
        assertEquals(Pos(3, 1), drop.world.spheres[0].pos)
        assertEquals(SphereStatus.CONSUMED, trace.finalSnapshot.world.spheres[0].status)
        assertEquals(3, trace.metrics.ticksUsed)
        assertEquals(true, trace.snapshots.drop(4).all { it.settling })
    }

    @Test
    fun `a1-08 - r1 e entregue pelo trilho durante o programa`() {
        val lvl = TestLevels.act1("a1-08")
        val trace = Simulator.run(lvl, lvl.referenceSolution)
        val activation = trace.eventLog.first { (_, e) -> e is WorldEvent.ReceiverActivated && e.receiverId == "r1" }
        assertEquals(8, activation.first) // solta no tick 6, rola nos ticks 6, 7 e 8
    }

    @Test
    fun `capitulo 1 carrega e libera terminais`() {
        val ch = ChapterParser.parse(java.io.File(TestLevels.assetsDir(), "chapters/ch1.json").readText())
        assertEquals(1, ch.number)
        assertEquals(BrainModule.BULB, ch.brainModule)
        assertEquals(listOf("t1-1", "t1-2", "t1-3"), ch.terminals.map { it.id })

        val progress = object : ProgressView {
            override fun isLevelCompleted(levelId: String) = levelId in setOf("a1-01", "a1-02")
            override fun chapterBrilho(chapter: Int) = 0.60
        }
        assertEquals(listOf("t1-1", "t1-3"), ch.unlockedTerminals(progress).map { it.id })
    }
}
