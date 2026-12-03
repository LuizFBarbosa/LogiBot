package br.com.logibot.engine.sim

import br.com.logibot.engine.Pos
import br.com.logibot.engine.TestLevels.android
import br.com.logibot.engine.TestLevels.level
import br.com.logibot.engine.TestLevels.receiver
import br.com.logibot.engine.TestLevels.sphere
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.GIRAR_DIR
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.ActionCommand.SOLTAR
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.world.SphereStatus
import br.com.logibot.engine.world.WorldEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Regra A.4: trilhos. */
class RailTest {

    private val wait = Program.of(Act(GIRAR_DIR))

    @Test
    fun `esfera solta no trilho rola ja no mesmo tick`() {
        // Android (0,1) → esfera em (1,1) → trilho > > > a partir de (2,1) → receptor (5,1)
        val lvl = level(listOf("######", "..>>>.", "######"), listOf(android(0, 1), sphere(1, 1), receiver(5, 1)).joinToString(","))
        val trace = Simulator.run(lvl, Program.of(Act(PEGAR), Act(ANDAR), Act(SOLTAR)))
        // Tick 3: SOLTAR em (2,1) e, na fase de mundo do MESMO tick, a esfera já vai para (3,1).
        val tick3 = trace.snapshots[3]
        assertEquals(Pos(3, 1), tick3.world.spheres[0].pos)
        assertTrue(tick3.events.contains(WorldEvent.SphereDropped(0, 0, Pos(2, 1))))
        assertTrue(tick3.events.contains(WorldEvent.SphereMoved(0, Pos(2, 1), Pos(3, 1))))
        assertEquals(Outcome.Solved, trace.outcome)
    }

    @Test
    fun `esfera para no batente e permanece`() {
        val lvl = level(listOf("######", ".>>B..", "######"), listOf(android(0, 1), sphere(1, 1), receiver(5, 1)).joinToString(","))
        val trace = Simulator.run(lvl, wait)
        val s = trace.finalSnapshot.world.spheres[0]
        assertEquals(Pos(2, 1), s.pos)
        assertEquals(SphereStatus.ON_BOARD, s.status)
        assertEquals(Outcome.Failed(FailureReason.OBJETIVO_NAO_ATINGIDO, 1, null), trace.outcome)
        // O assentamento termina assim que nada muda (a esfera "tenta" mas fica).
        assertTrue(trace.snapshots.size <= 3)
    }

    @Test
    fun `esfera cai no vazio e e destruida`() {
        val lvl = level(listOf("######", ".>>~..", "######"), listOf(android(0, 1), sphere(1, 1), receiver(5, 1)).joinToString(","))
        val trace = Simulator.run(lvl, wait)
        val s = trace.finalSnapshot.world.spheres[0]
        assertEquals(SphereStatus.FELL, s.status)
        assertEquals(Pos(3, 1), s.pos)
        assertTrue(trace.eventLog.any { it.second == WorldEvent.SphereFell(0, Pos(3, 1)) })
    }

    @Test
    fun `trilho entrega no receptor e ativa`() {
        val lvl = level(listOf("#####", ".>>..", "#####"), listOf(android(0, 1), sphere(1, 1), receiver(3, 1)).joinToString(","))
        val trace = Simulator.run(lvl, wait)
        assertEquals(Outcome.Solved, trace.outcome)
        assertEquals(SphereStatus.CONSUMED, trace.finalSnapshot.world.spheres[0].status)
    }

    @Test
    fun `trilho terminando em chao - esfera sai do trilho e para`() {
        val lvl = level(listOf("######", ".>....", "######"), listOf(android(0, 1), sphere(1, 1), receiver(5, 1)).joinToString(","))
        val s = Simulator.run(lvl, wait).finalSnapshot.world.spheres[0]
        assertEquals(Pos(2, 1), s.pos)
        assertEquals(SphereStatus.ON_BOARD, s.status)
    }

    @Test
    fun `esferas sao processadas em ordem de indice`() {
        val tiles = listOf("#######", ".>>>>B.", "#######")
        // esfera 0 à frente da esfera 1: a 0 anda primeiro e libera o tile para a 1 no mesmo tick.
        val ahead = level(tiles, listOf(android(0, 1), sphere(2, 1), sphere(1, 1), receiver(6, 1)).joinToString(","))
        val w1 = Simulator.run(ahead, wait).snapshots[1].world
        assertEquals(Pos(3, 1), w1.spheres[0].pos)
        assertEquals(Pos(2, 1), w1.spheres[1].pos)

        // esfera 0 atrás da esfera 1: a 0 encontra o tile ocupado e espera um tick.
        val behind = level(tiles, listOf(android(0, 1), sphere(1, 1), sphere(2, 1), receiver(6, 1)).joinToString(","))
        val w2 = Simulator.run(behind, wait).snapshots[1].world
        assertEquals(Pos(1, 1), w2.spheres[0].pos)
        assertEquals(Pos(3, 1), w2.spheres[1].pos)
    }

    @Test
    fun `android no caminho segura a esfera`() {
        // ^ em (1,2) leva a esfera para (1,1), onde está o Android
        val lvl = level(listOf("####", "#..#", "#^.#", "####"), listOf(android(1, 1, "E"), sphere(1, 2), receiver(2, 1)).joinToString(","))
        val trace = Simulator.run(lvl, wait)
        assertEquals(Pos(1, 2), trace.finalSnapshot.world.spheres[0].pos)
        assertFalse(trace.finalSnapshot.world.receiver("r1")!!.active)
    }
}
