package br.com.logibot.engine

/** Coordenada no grid: x cresce para a direita (Leste), y cresce para baixo (Sul). */
data class Pos(val x: Int, val y: Int) {
    operator fun plus(d: Direction): Pos = Pos(x + d.dx, y + d.dy)
    override fun toString(): String = "($x,$y)"
}
