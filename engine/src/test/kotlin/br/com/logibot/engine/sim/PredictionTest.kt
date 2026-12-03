package br.com.logibot.engine.sim

import br.com.logibot.engine.Pos
import br.com.logibot.engine.TestLevels
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.Program
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Modo Prever: correção e ponto de surpresa (seção 11). */
class PredictionTest {

    private val a107 = TestLevels.act1("a1-07")
    private val trace107 = Simulator.run(a107, a107.referenceSolution)

    @Test
    fun `acertar o tile final da esfera`() {
        val r = PredictionJudge.judge(trace107, Prediction.SphereTile(0, Pos(6, 3)))
        assertTrue(r.correct)
        assertNull(r.surpriseIndex)
    }

    @Test
    fun `prever um tile do caminho - surpresa quando a esfera sai dele`() {
        // a esfera passa por (4,2) no snapshot 5 e sai no 6
        val r = PredictionJudge.judge(trace107, Prediction.SphereTile(0, Pos(4, 2)))
        assertFalse(r.correct)
        assertEquals(SurpriseKind.PASSED_THROUGH, r.surpriseKind)
        assertEquals(6, r.surpriseIndex)
        assertEquals(Pos(6, 3), r.actualTile)
    }

    @Test
    fun `prever um tile fora do caminho - surpresa quando a esfera chega ao estado final`() {
        val r = PredictionJudge.judge(trace107, Prediction.SphereTile(0, Pos(0, 1)))
        assertFalse(r.correct)
        assertEquals(SurpriseKind.SETTLED_ELSEWHERE, r.surpriseKind)
        assertEquals(trace107.snapshots.lastIndex, r.surpriseIndex) // consumida no último snapshot
    }

    @Test
    fun `receptores ativos - acerto, acendeu sem esperar e nunca acendeu`() {
        val a204 = TestLevels.act1("a2-04") // k1 = AND, k2 = OR, k3 = NOT(l1)
        val t = Simulator.run(a204, a204.referenceSolution)
        assertEquals(listOf("k1", "k2", "k3"), PredictionJudge.terms(a204))
        assertTrue(PredictionJudge.judge(t, Prediction.ActiveTerms(setOf("k1", "k2"))).correct)

        // previu só k1: k2 acendeu antes (quando a primeira alavanca ligou, no snapshot 3)
        val r1 = PredictionJudge.judge(t, Prediction.ActiveTerms(setOf("k1")))
        assertEquals(SurpriseKind.UNEXPECTED_ACTIVE, r1.surpriseKind)
        assertEquals("k2", r1.surpriseTerm)
        assertEquals(3, r1.surpriseIndex)

        // previu k3 também: k3 nunca está aceso no fim
        val r2 = PredictionJudge.judge(t, Prediction.ActiveTerms(setOf("k1", "k2", "k3")))
        assertEquals(SurpriseKind.NEVER_ACTIVE, r2.surpriseKind)
        assertEquals("k3", r2.surpriseTerm)
    }

    @Test
    fun `diagnostico aponta motivo, tick e bloco`() {
        val a101 = TestLevels.act1("a1-01")
        assertNull(Diagnostics.of(Simulator.run(a101, a101.referenceSolution)))
        val d = Diagnostics.of(Simulator.run(a101, Program.of(Act(ActionCommand.ANDAR), Act(ActionCommand.ANDAR))))!!
        assertEquals(FailureReason.BLOQUEADO, d.reason)
        assertEquals(2, d.tick)
        assertEquals(2, d.snapshotIndex)
        assertEquals(listOf(1), d.blockPath!!.indices)
    }
}
