package br.com.logibot.engine.sim

import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.Condition
import br.com.logibot.engine.world.SphereColor
import br.com.logibot.engine.world.SphereStatus
import br.com.logibot.engine.world.Tile
import br.com.logibot.engine.world.World
import br.com.logibot.engine.world.WorldEvent

data class ActionResult(val world: World, val failure: FailureReason?)

/** Semântica dos comandos de ação (seção 4 + regras A.2 e A.3). Funções puras. */
object Actions {

    fun apply(world: World, robot: Int, command: ActionCommand, events: MutableList<WorldEvent>?): ActionResult {
        val r = world.robots[robot]
        val front = r.front
        fun fail(reason: FailureReason): ActionResult {
            events?.add(WorldEvent.ActionFailed(robot, reason, front))
            return ActionResult(world, reason)
        }
        return when (command) {
            ActionCommand.GIRAR_ESQ, ActionCommand.GIRAR_DIR -> {
                val nd = if (command == ActionCommand.GIRAR_ESQ) r.dir.turnLeft() else r.dir.turnRight()
                events?.add(WorldEvent.RobotTurned(robot, r.dir, nd))
                ActionResult(world.withRobot(robot, r.copy(dir = nd)), null)
            }
            ActionCommand.ANDAR -> {
                val f = walkFailure(world, robot)
                if (f != null) fail(f) else {
                    events?.add(WorldEvent.RobotMoved(robot, r.pos, front))
                    ActionResult(world.withRobot(robot, r.copy(pos = front)), null)
                }
            }
            ActionCommand.PEGAR -> {
                if (r.carrying != null) return fail(FailureReason.MAO_CHEIA)
                val si = world.sphereIndexAt(front)
                if (si < 0) return fail(FailureReason.NADA_PARA_PEGAR)
                events?.add(WorldEvent.SpherePicked(robot, si, front))
                val w = world.withSphere(si, world.spheres[si].copy(pos = null, status = SphereStatus.CARRIED))
                ActionResult(w.withRobot(robot, r.copy(carrying = si)), null)
            }
            ActionCommand.SOLTAR -> {
                val si = r.carrying ?: return fail(FailureReason.NADA_PARA_SOLTAR)
                val tile = world.grid[front]
                val rIdx = world.receiverIndexAt(front)
                when {
                    tile == Tile.WALL -> fail(FailureReason.BLOQUEADO)
                    tile == Tile.VOID -> fail(FailureReason.VAZIO)
                    rIdx >= 0 && !world.receivers[rIdx].accepts(world.spheres[si].color) -> fail(FailureReason.COR_ERRADA)
                    rIdx >= 0 -> {
                        // Receptor: ativa para sempre e consome a esfera (regra A.3).
                        val rc = world.receivers[rIdx]
                        events?.add(WorldEvent.SphereDropped(robot, si, front))
                        events?.add(WorldEvent.ReceiverActivated(rc.id, si, front))
                        val w = world
                            .withSphere(si, world.spheres[si].copy(pos = front, status = SphereStatus.CONSUMED))
                            .copy(receivers = world.receivers.toMutableList().also { it[rIdx] = rc.copy(active = true) })
                        ActionResult(w.withRobot(robot, r.copy(carrying = null)), null)
                    }
                    tile == Tile.STOP || world.sphereIndexAt(front) >= 0 || world.robotIndexAt(front) >= 0 ||
                        world.hasFixtureAt(front) ->
                        fail(FailureReason.BLOQUEADO)
                    else -> {
                        // Chão: fica parada. Trilho: rola já na fase de mundo deste tick (regra A.4).
                        events?.add(WorldEvent.SphereDropped(robot, si, front))
                        val w = world.withSphere(si, world.spheres[si].copy(pos = front, status = SphereStatus.ON_BOARD))
                        ActionResult(w.withRobot(robot, r.copy(carrying = null)), null)
                    }
                }
            }
            ActionCommand.ACIONAR -> {
                val li = world.leverIndexAt(front)
                val vi = world.valveIndexAt(front)
                when {
                    li >= 0 -> {
                        val l = world.levers[li]
                        events?.add(WorldEvent.Toggled(l.id, !l.on))
                        ActionResult(world.copy(levers = world.levers.toMutableList().also { it[li] = l.copy(on = !l.on) }), null)
                    }
                    vi >= 0 -> {
                        val v = world.valves[vi]
                        events?.add(WorldEvent.Toggled(v.id, !v.open))
                        ActionResult(world.copy(valves = world.valves.toMutableList().also { it[vi] = v.copy(open = !v.open) }), null)
                    }
                    else -> fail(FailureReason.NADA_PARA_ACIONAR)
                }
            }
        }
    }

    /** Regra A.2: só chão `.` sem entidade é caminhável. null = pode andar. */
    fun walkFailure(world: World, robot: Int): FailureReason? {
        val front = world.robots[robot].front
        val tile = world.grid[front]
        return when {
            tile == Tile.WALL -> FailureReason.PAREDE
            tile == Tile.VOID -> FailureReason.VAZIO
            tile != Tile.FLOOR -> FailureReason.BLOQUEADO
            world.sphereIndexAt(front) >= 0 || world.robotIndexAt(front) >= 0 || world.hasFixtureAt(front) ->
                FailureReason.BLOQUEADO
            else -> null
        }
    }
}

/** Sensores (Ato 3). Definições provisórias registradas em DECISIONS.md. */
object Conditions {
    fun evaluate(world: World, robot: Int, condition: Condition): Boolean {
        val r = world.robots[robot]
        val frontSphere = world.sphereIndexAt(r.front)
        val color: SphereColor? = r.carrying?.let { world.spheres[it].color }
            ?: frontSphere.takeIf { it >= 0 }?.let { world.spheres[it].color }
        return when (condition) {
            Condition.ESFERA_A_FRENTE -> frontSphere >= 0
            Condition.CAMINHO_LIVRE -> Actions.walkFailure(world, robot) == null
            Condition.CANO_CHEIO -> pipeFullAt(world, r.front)
            Condition.COR_AZUL -> color == SphereColor.BLUE
            Condition.COR_VERMELHO -> color == SphereColor.RED
            Condition.COR_VERDE -> color == SphereColor.GREEN
            Condition.PILHA_VAZIA -> r.carrying == null
        }
    }

    /** Cano cheio à frente: célula já alcançada pelo líquido ou tanque cheio. */
    private fun pipeFullAt(world: World, p: br.com.logibot.engine.Pos): Boolean =
        world.pipes.any { pipe -> pipe.cells.take(pipe.filled).contains(p) } ||
            world.tanks.any { it.pos == p && world.pipe(it.pipe)?.full == true }
}
