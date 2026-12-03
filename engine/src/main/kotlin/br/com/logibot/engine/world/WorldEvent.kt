package br.com.logibot.engine.world

import br.com.logibot.engine.Direction
import br.com.logibot.engine.Pos
import br.com.logibot.engine.sim.FailureReason

/** Eventos de um tick (alimentam o EventLog, os marcadores do scrubber e os sons). */
sealed interface WorldEvent {
    data class RobotMoved(val robot: Int, val from: Pos, val to: Pos) : WorldEvent
    data class RobotTurned(val robot: Int, val from: Direction, val to: Direction) : WorldEvent
    data class SpherePicked(val robot: Int, val sphere: Int, val at: Pos) : WorldEvent
    data class SphereDropped(val robot: Int, val sphere: Int, val at: Pos) : WorldEvent
    data class SphereMoved(val sphere: Int, val from: Pos, val to: Pos) : WorldEvent
    data class SphereFell(val sphere: Int, val at: Pos) : WorldEvent
    data class ReceiverActivated(val receiverId: String, val sphere: Int, val at: Pos) : WorldEvent

    /** Comando falhou (colisão, queda, mão cheia...). [at] é o tile alvo. */
    data class ActionFailed(val robot: Int, val reason: FailureReason, val at: Pos) : WorldEvent

    /** Alavanca ligada/desligada ou válvula aberta/fechada (ACIONAR). */
    data class Toggled(val id: String, val on: Boolean) : WorldEvent

    /** Lâmpada acendeu ou tanque encheu (termo de objetivo/sinal ficou ativo). */
    data class Activated(val id: String) : WorldEvent

    data class DoorChanged(val id: String, val open: Boolean) : WorldEvent

    /** Todos os termos do objetivo ficaram satisfeitos pela primeira vez. */
    data object GoalSatisfied : WorldEvent
}
