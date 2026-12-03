package br.com.logibot.engine.program

import br.com.logibot.engine.TestLevels
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ProgramDiffTest {

    @Test
    fun `diff marca blocos que so existem de um lado`() {
        val atual = ProgramJson.decodeFromString("""["PEGAR","ANDAR","ANDAR","ANDAR","SOLTAR"]""")
        val melhor = ProgramJson.decodeFromString("""["PEGAR",{"op":"REPETIR","n":3,"body":["ANDAR"]},"SOLTAR"]""")
        val (l, r) = ProgramDiff.diff(atual, melhor)
        assertEquals(listOf("PEGAR", "ANDAR", "ANDAR", "ANDAR", "SOLTAR"), l.map { it.text })
        assertEquals(2, l.count { it.kind == DiffToken.Kind.ONLY_LEFT })
        assertEquals(listOf("REPETIR 3", "{", "}"), r.filter { it.kind == DiffToken.Kind.ONLY_RIGHT }.map { it.text })
        assertTrue(l.first().kind == DiffToken.Kind.SAME && r.last().kind == DiffToken.Kind.SAME)
    }

    @Test
    fun `programas iguais nao tem diferencas`() {
        val p = TestLevels.act1("a1-06").referenceSolution
        val (l, r) = ProgramDiff.diff(p, p)
        assertTrue((l + r).all { it.kind == DiffToken.Kind.SAME })
    }

    @Test
    fun `codigo de compartilhamento faz ida e volta`() {
        for (id in TestLevels.ACT1_IDS) {
            val p = TestLevels.act1(id).referenceSolution
            val code = ProgramShareCode.encode(p)
            assertTrue(code.startsWith("LB1."))
            assertEquals(p, ProgramShareCode.decode(code))
        }
        assertThrows<IllegalArgumentException> { ProgramShareCode.decode("XX") }
    }
}
