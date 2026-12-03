package br.com.logibot.engine.sim

import br.com.logibot.engine.Direction
import br.com.logibot.engine.Pos
import br.com.logibot.engine.TestLevels.android
import br.com.logibot.engine.TestLevels.level
import br.com.logibot.engine.TestLevels.receiver
import br.com.logibot.engine.TestLevels.sphere
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.ActionCommand.ACIONAR
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.GIRAR_DIR
import br.com.logibot.engine.program.ActionCommand.GIRAR_ESQ
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.ActionCommand.SOLTAR
import br.com.logibot.engine.world.SphereStatus
import br.com.logibot.engine.world.World
import br.com.logibot.engine.world.WorldEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/** Cada comando de ação, inclusive as regras A.2 (caminhável) e A.3 (SOLTAR). */
class ActionsTest {

    /** Corredor horizontal: linha 1 = [row]; Android em (0,1) olhando para Leste; r1 no fim. */
    private fun corridor(row: String, vararg extra: String): World {
        val wall = "#".repeat(row.length)
        val ents = (listOf(android(0, 1)) + extra + receiver(row.length - 1, 1)).joinToString(",")
        return level(listOf(wall, row, wall), ents).initialWorld
    }

    private fun run(world: World, vararg cmds: ActionCommand): Pair<World, FailureReason?> {
        var w = world
        for (c in cmds) {
            val r = Actions.apply(w, 0, c, null)
            if (r.failure != null) return r.world to r.failure
            w = r.world
        }
        return w to null
    }

    @Nested
    inner class Andar {
        @Test
        fun `avanca um tile na direcao atual`() {
            val (w, f) = run(corridor("....."), ANDAR, ANDAR)
            assertNull(f)
            assertEquals(Pos(2, 1), w.robots[0].pos)
        }

        @Test
        fun `parede e fora do grid falham com PAREDE`() {
            val w = corridor(".....")
            assertEquals(FailureReason.PAREDE, run(w, GIRAR_ESQ, ANDAR).second) // norte = parede
            assertEquals(FailureReason.PAREDE, run(w, GIRAR_DIR, GIRAR_DIR, ANDAR).second) // oeste = fora do grid
        }

        @Test
        fun `vazio falha com VAZIO`() {
            assertEquals(FailureReason.VAZIO, run(corridor(".~..."), ANDAR).second)
        }

        @Test
        fun `regra A2 - trilho e batente nao sao caminhaveis`() {
            assertEquals(FailureReason.BLOQUEADO, run(corridor(".>..."), ANDAR).second)
            assertEquals(FailureReason.BLOQUEADO, run(corridor(".B..."), ANDAR).second)
        }

        @Test
        fun `regra A2 - esfera e receptor bloqueiam`() {
            assertEquals(FailureReason.BLOQUEADO, run(corridor("....", sphere(1, 1)), ANDAR).second)
            assertEquals(FailureReason.BLOQUEADO, run(corridor(".."), ANDAR).second) // receptor em (1,1)
        }

        @Test
        fun `falha nao altera o mundo e registra o evento`() {
            val w = corridor(".~...")
            val events = mutableListOf<WorldEvent>()
            val r = Actions.apply(w, 0, ANDAR, events)
            assertSame(w, r.world)
            assertEquals(WorldEvent.ActionFailed(0, FailureReason.VAZIO, Pos(1, 1)), events.single())
        }
    }

    @Test
    fun `girar muda so a direcao`() {
        val (w, _) = run(corridor("....."), GIRAR_DIR)
        assertEquals(Direction.S, w.robots[0].dir)
        assertEquals(Pos(0, 1), w.robots[0].pos)
        assertEquals(Direction.N, run(corridor("....."), GIRAR_ESQ).first.robots[0].dir)
    }

    @Nested
    inner class Pegar {
        @Test
        fun `pega a esfera a frente`() {
            val (w, f) = run(corridor("....", sphere(1, 1)), PEGAR)
            assertNull(f)
            assertEquals(0, w.robots[0].carrying)
            assertEquals(SphereStatus.CARRIED, w.spheres[0].status)
        }

        @Test
        fun `nada para pegar`() {
            assertEquals(FailureReason.NADA_PARA_PEGAR, run(corridor("...."), PEGAR).second)
        }

        @Test
        fun `mao cheia`() {
            val w = corridor(".....", sphere(1, 1), sphere(2, 1))
            assertEquals(FailureReason.MAO_CHEIA, run(w, PEGAR, ANDAR, PEGAR).second)
        }
    }

    @Nested
    inner class Soltar {
        @Test
        fun `no chao a esfera fica parada`() {
            val (w, f) = run(corridor(".....", sphere(1, 1)), PEGAR, GIRAR_DIR, GIRAR_DIR, GIRAR_DIR, GIRAR_DIR, SOLTAR)
            assertNull(f)
            assertEquals(Pos(1, 1), w.spheres[0].pos)
            assertEquals(SphereStatus.ON_BOARD, w.spheres[0].status)
        }

        @Test
        fun `regra A3 - no receptor ativa para sempre e consome a esfera`() {
            val (w, f) = run(corridor("...", sphere(1, 1)), PEGAR, ANDAR, SOLTAR)
            assertNull(f)
            assertTrue(w.receiver("r1")!!.active)
            assertEquals(SphereStatus.CONSUMED, w.spheres[0].status)
            assertNull(w.robots[0].carrying)
            assertEquals(-1, w.sphereIndexAt(Pos(2, 1)))
        }

        @Test
        fun `vazio falha com VAZIO e parede ou batente com BLOQUEADO`() {
            assertEquals(FailureReason.VAZIO, run(corridor("..~..", sphere(1, 1)), PEGAR, ANDAR, SOLTAR).second)
            assertEquals(FailureReason.BLOQUEADO, run(corridor("..B..", sphere(1, 1)), PEGAR, ANDAR, SOLTAR).second)
            assertEquals(FailureReason.BLOQUEADO, run(corridor(".....", sphere(1, 1)), PEGAR, GIRAR_ESQ, SOLTAR).second)
        }

        @Test
        fun `tile ocupado por esfera falha com BLOQUEADO`() {
            val w = corridor("......", sphere(1, 1), sphere(2, 1))
            assertEquals(FailureReason.BLOQUEADO, run(w, PEGAR, ANDAR, SOLTAR).second)
        }

        @Test
        fun `sem esfera falha com NADA_PARA_SOLTAR`() {
            assertEquals(FailureReason.NADA_PARA_SOLTAR, run(corridor("...."), SOLTAR).second)
        }
    }

    @Test
    fun `acionar sem nada a frente falha (alavancas chegam no Ato 2)`() {
        assertEquals(FailureReason.NADA_PARA_ACIONAR, run(corridor("...."), ACIONAR).second)
    }
}
