package br.com.logibot.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class DirectionTest {

    @ParameterizedTest
    @EnumSource(Direction::class)
    fun `quatro giros a direita voltam a direcao original`(d: Direction) {
        assertEquals(d, d.turnRight().turnRight().turnRight().turnRight())
    }

    @ParameterizedTest
    @EnumSource(Direction::class)
    fun `girar esquerda desfaz girar direita`(d: Direction) {
        assertEquals(d, d.turnRight().turnLeft())
        assertEquals(d, d.turnLeft().turnRight())
    }

    @ParameterizedTest
    @EnumSource(Direction::class)
    fun `oposto anula o deslocamento`(d: Direction) {
        val o = d.opposite()
        assertEquals(0, d.dx + o.dx)
        assertEquals(0, d.dy + o.dy)
    }

    @Test
    fun `sentido horario segue N E S W`() {
        assertEquals(Direction.E, Direction.N.turnRight())
        assertEquals(Direction.S, Direction.E.turnRight())
        assertEquals(Direction.W, Direction.N.turnLeft())
    }

    @Test
    fun `fromCode aceita codigos do JSON e rejeita invalidos`() {
        assertEquals(Direction.E, Direction.fromCode("E"))
        assertEquals(Direction.W, Direction.fromCode("w"))
        assertThrows<IllegalArgumentException> { Direction.fromCode("X") }
    }
}
