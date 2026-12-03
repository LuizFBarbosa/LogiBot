package br.com.logibot.engine.world

import br.com.logibot.engine.Direction
import br.com.logibot.engine.Pos

/** Terreno estático. Entidades (android, esferas, receptores...) nunca ficam aqui. */
enum class Tile(val symbol: Char, val railDirection: Direction? = null) {
    FLOOR('.'),
    WALL('#'),
    VOID('~'),
    RAIL_E('>', Direction.E),
    RAIL_W('<', Direction.W),
    RAIL_N('^', Direction.N),
    RAIL_S('v', Direction.S),
    STOP('B');

    val isRail: Boolean get() = railDirection != null

    companion object {
        fun fromSymbol(c: Char): Tile? = entries.firstOrNull { it.symbol == c }
    }
}

/**
 * Grid imutável, compartilhado por referência entre todos os snapshots (nunca é copiado).
 * Fora dos limites conta como parede (regra A.1).
 */
class Grid private constructor(val width: Int, val height: Int, private val cells: Array<Tile>) {

    fun inBounds(p: Pos): Boolean = p.x in 0 until width && p.y in 0 until height

    operator fun get(p: Pos): Tile = if (inBounds(p)) cells[p.y * width + p.x] else Tile.WALL

    operator fun get(x: Int, y: Int): Tile = get(Pos(x, y))

    val hasRails: Boolean = cells.any { it.isRail }

    fun rows(): List<String> = (0 until height).map { y ->
        buildString { for (x in 0 until width) append(cells[y * width + x].symbol) }
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is Grid && other.width == width && other.height == height && other.cells.contentEquals(cells))

    override fun hashCode(): Int = 31 * (31 * width + height) + rows().hashCode()

    override fun toString(): String = rows().joinToString("\n")

    companion object {
        fun parse(rows: List<String>): Grid {
            require(rows.isNotEmpty()) { "grid vazio" }
            val w = rows[0].length
            require(w > 0) { "grid sem colunas" }
            require(rows.all { it.length == w }) { "todas as linhas do grid devem ter $w colunas" }
            val cells = Array(w * rows.size) { i ->
                val c = rows[i / w][i % w]
                Tile.fromSymbol(c) ?: throw IllegalArgumentException("tile inválido '$c' em (${i % w},${i / w})")
            }
            return Grid(w, rows.size, cells)
        }
    }
}
