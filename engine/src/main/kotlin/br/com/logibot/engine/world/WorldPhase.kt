package br.com.logibot.engine.world

import br.com.logibot.engine.Pos

/**
 * Fase de "mundo" de um tick: cada elemento do tabuleiro é um tipo selado com `step`.
 * Ordem fixa (seção 3): esferas em trilhos -> líquido nos canos -> corrente/portas lógicas -> máquinas.
 */
sealed interface WorldPhase {
    fun step(world: World, events: MutableList<WorldEvent>?): World
}

/**
 * Trilhos (regra A.4): toda esfera sobre trilho tenta andar 1 tile na direção do trilho,
 * em ordem de índice. Próximo tile:
 * - receptor que aceita a cor -> ativa e a esfera é consumida (receptor de outra cor: fica parada);
 * - parede/fora, batente, outra esfera, Android ou peça fixa (alavanca, porta fechada...) -> permanece;
 * - vazio -> cai e é destruída;
 * - trilho -> move;
 * - chão comum (inclui porta aberta) -> move e para ali. [Decisão 2.3]
 */
data object RailPhase : WorldPhase {
    override fun step(world: World, events: MutableList<WorldEvent>?): World {
        val grid = world.grid
        if (!grid.hasRails) return world
        if (world.spheres.none { it.status == SphereStatus.ON_BOARD && it.pos != null && grid[it.pos].isRail }) return world

        val spheres = world.spheres.toMutableList()
        var receivers: MutableList<Receiver>? = null
        var changed = false

        fun sphereAt(p: Pos): Boolean = spheres.any { it.status == SphereStatus.ON_BOARD && it.pos == p }

        for (i in spheres.indices) {
            val s = spheres[i]
            if (s.status != SphereStatus.ON_BOARD) continue
            val pos = s.pos ?: continue
            val dir = grid[pos].railDirection ?: continue
            val next = pos + dir
            val tile = grid[next]
            val rIdx = (receivers ?: world.receivers).indexOfFirst { it.pos == next }
            when {
                tile == Tile.WALL -> Unit
                rIdx >= 0 -> {
                    val rs = receivers ?: world.receivers.toMutableList().also { receivers = it }
                    if (rs[rIdx].accepts(s.color)) {
                        rs[rIdx] = rs[rIdx].copy(active = true)
                        spheres[i] = s.copy(pos = next, status = SphereStatus.CONSUMED)
                        events?.add(WorldEvent.SphereMoved(i, pos, next))
                        events?.add(WorldEvent.ReceiverActivated(rs[rIdx].id, i, next))
                        changed = true
                    }
                }
                tile == Tile.STOP || sphereAt(next) || world.robotIndexAt(next) >= 0 || world.hasFixtureAt(next) -> Unit
                tile == Tile.VOID -> {
                    spheres[i] = s.copy(pos = next, status = SphereStatus.FELL)
                    events?.add(WorldEvent.SphereFell(i, next))
                    changed = true
                }
                else -> {
                    spheres[i] = s.copy(pos = next)
                    events?.add(WorldEvent.SphereMoved(i, pos, next))
                    changed = true
                }
            }
        }
        if (!changed) return world
        return world.copy(spheres = spheres, receivers = receivers ?: world.receivers)
    }
}

/** Líquido: em cada cano com válvula aberta, a frente do líquido avança 1 célula por tick. */
data object LiquidPhase : WorldPhase {
    override fun step(world: World, events: MutableList<WorldEvent>?): World {
        if (world.pipes.isEmpty()) return world
        var changed = false
        val pipes = world.pipes.map { p ->
            val open = world.valves.firstOrNull { it.id == p.valve }?.open == true
            if (open && !p.full) {
                changed = true
                val np = p.copy(filled = p.filled + 1)
                if (np.full) world.tanks.filter { it.pipe == p.id }.forEach { events?.add(WorldEvent.Activated(it.id)) }
                np
            } else p
        }
        return if (changed) world.copy(pipes = pipes) else world
    }
}

/**
 * Corrente + portas lógicas + máquinas: os sinais (alavancas, receptores, tanques e portas lógicas,
 * combinacionais) definem lâmpadas acesas e portas abertas. Uma porta não fecha com algo em cima.
 */
data object MachinePhase : WorldPhase {
    override fun step(world: World, events: MutableList<WorldEvent>?): World {
        if (world.doors.isEmpty() && world.lamps.isEmpty()) return world
        var changed = false
        val lamps = world.lamps.map { l ->
            val on = world.signal(l.input)
            if (on != l.on) {
                changed = true
                if (on) events?.add(WorldEvent.Activated(l.id))
                l.copy(on = on)
            } else l
        }
        val doors = world.doors.map { d ->
            val want = world.signal(d.input)
            val occupied = world.robotIndexAt(d.pos) >= 0 || world.sphereIndexAt(d.pos) >= 0
            val open = want || (d.open && occupied)
            if (open != d.open) {
                changed = true
                events?.add(WorldEvent.DoorChanged(d.id, open))
                d.copy(open = open)
            } else d
        }
        return if (changed) world.copy(lamps = lamps, doors = doors) else world
    }
}

object WorldPhases {
    /** Ordem fixa das fases de mundo (seção 3). */
    val ORDER: List<WorldPhase> = listOf(RailPhase, LiquidPhase, MachinePhase)

    fun step(world: World, events: MutableList<WorldEvent>?): World {
        var w = world
        for (p in ORDER) w = p.step(w, events)
        return w
    }
}
