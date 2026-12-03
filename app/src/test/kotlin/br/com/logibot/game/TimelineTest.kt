package br.com.logibot.game

import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.sim.Simulator
import br.com.logibot.testing.FileLevelRepository
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TimelineTest {

    private val repo = FileLevelRepository()
    private fun level(id: String) = runBlocking { repo.level(id)!!.level }

    @Test
    fun `marcadores da a1-01 - pegar, receptor e objetivo`() {
        val l = level("a1-01")
        val m = Timeline.markers(Simulator.run(l, l.referenceSolution))
        assertEquals(
            listOf(
                TimelineMarker(2, MarkerKind.SPHERE_PICKED),
                TimelineMarker(6, MarkerKind.RECEIVER_ACTIVATED),
                TimelineMarker(6, MarkerKind.GOAL),
            ),
            m,
        )
    }

    @Test
    fun `falha de acao e falha sem evento viram marcador de falha`() {
        val l = level("a1-01")
        val walkIntoSphere = Simulator.run(l, Program.of(Act(ActionCommand.ANDAR), Act(ActionCommand.ANDAR)))
        assertEquals(listOf(TimelineMarker(2, MarkerKind.FAILURE)), Timeline.markers(walkIntoSphere))

        val notDone = Simulator.run(l, Program.of(Act(ActionCommand.ANDAR)))
        assertEquals(listOf(TimelineMarker(1, MarkerKind.FAILURE)), Timeline.markers(notDone))
    }

    @Test
    fun `breakpoint em comando dentro de laco pausa a cada volta, em conteiner so na entrada`() {
        val l = level("a1-04") // PEGAR, REPETIR 9 { ANDAR }, SOLTAR
        val t = Simulator.run(l, l.referenceSolution)
        val inner = setOf(BlockPath(0, listOf(1, 0)))
        val container = setOf(BlockPath(0, listOf(1)))
        assertFalse(Timeline.shouldPauseBefore(t, 1, inner)) // snapshot 1 = PEGAR
        assertTrue((2..10).all { Timeline.shouldPauseBefore(t, it, inner) })
        assertTrue(Timeline.shouldPauseBefore(t, 2, container))
        assertTrue((3..11).none { Timeline.shouldPauseBefore(t, it, container) })
        assertEquals(BlockPath(0, listOf(1, 0)), Timeline.breakpointAt(t, 2, inner + container))
    }

    @Test
    fun `navegacao entre eventos`() {
        val markers = listOf(TimelineMarker(2, MarkerKind.SPHERE_PICKED), TimelineMarker(6, MarkerKind.GOAL))
        assertEquals(2, Timeline.nextEvent(markers, 0))
        assertEquals(6, Timeline.nextEvent(markers, 2))
        assertNull(Timeline.nextEvent(markers, 6))
        assertEquals(2, Timeline.previousEvent(markers, 6))
        assertNull(Timeline.previousEvent(markers, 2))
    }
}
