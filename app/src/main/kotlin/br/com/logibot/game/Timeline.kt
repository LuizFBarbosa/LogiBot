package br.com.logibot.game

import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.engine.sim.Trace
import br.com.logibot.engine.world.WorldEvent

/** Tipos de marcador da linha do tempo; cada um tem forma própria (não depende só de cor). */
enum class MarkerKind { SPHERE_PICKED, RECEIVER_ACTIVATED, VALVE_TOGGLED, FAILURE, GOAL, SURPRISE }

data class TimelineMarker(val index: Int, val kind: MarkerKind)

/** Lógica pura da linha do tempo (marcadores, breakpoints, navegação por eventos). */
object Timeline {

    fun markers(trace: Trace): List<TimelineMarker> {
        val out = ArrayList<TimelineMarker>()
        for (s in trace.snapshots) {
            for (e in s.events) {
                val kind = when (e) {
                    is WorldEvent.SpherePicked -> MarkerKind.SPHERE_PICKED
                    is WorldEvent.ReceiverActivated, is WorldEvent.Activated -> MarkerKind.RECEIVER_ACTIVATED
                    is WorldEvent.Toggled -> MarkerKind.VALVE_TOGGLED
                    is WorldEvent.ActionFailed -> MarkerKind.FAILURE
                    WorldEvent.GoalSatisfied -> MarkerKind.GOAL
                    else -> null
                }
                if (kind != null && out.none { it.index == s.index && it.kind == kind }) out += TimelineMarker(s.index, kind)
            }
        }
        // Falhas sem evento de ação (bateria, timeout, objetivo) marcam o último snapshot.
        val o = trace.outcome
        if (o !is Outcome.Solved && out.none { it.kind == MarkerKind.FAILURE }) {
            out += TimelineMarker(trace.snapshots.lastIndex, MarkerKind.FAILURE)
        }
        return out.sortedBy { it.index }
    }

    private fun BlockPath.startsWith(prefix: BlockPath): Boolean =
        function == prefix.function && indices.size >= prefix.indices.size &&
            indices.subList(0, prefix.indices.size) == prefix.indices

    /**
     * Deve pausar ANTES de mostrar o snapshot [nextIndex]? Sim se o bloco que o produz é um
     * breakpoint (comando) ou se a execução ENTRA num contêiner marcado.
     */
    fun shouldPauseBefore(trace: Trace, nextIndex: Int, breakpoints: Set<BlockPath>): Boolean {
        if (breakpoints.isEmpty()) return false
        val pc = trace.snapshots.getOrNull(nextIndex)?.programCounter ?: return false
        val prev = trace.snapshots.getOrNull(nextIndex - 1)?.programCounter
        return breakpoints.any { bp -> pc == bp || (pc.startsWith(bp) && (prev == null || !prev.startsWith(bp))) }
    }

    /** O breakpoint que causou a pausa (para destacar). */
    fun breakpointAt(trace: Trace, nextIndex: Int, breakpoints: Set<BlockPath>): BlockPath? {
        val pc = trace.snapshots.getOrNull(nextIndex)?.programCounter ?: return null
        return breakpoints.filter { pc.startsWith(it) }.maxByOrNull { it.indices.size }
    }

    fun nextEvent(markers: List<TimelineMarker>, index: Int): Int? = markers.firstOrNull { it.index > index }?.index

    fun previousEvent(markers: List<TimelineMarker>, index: Int): Int? = markers.lastOrNull { it.index < index }?.index
}
