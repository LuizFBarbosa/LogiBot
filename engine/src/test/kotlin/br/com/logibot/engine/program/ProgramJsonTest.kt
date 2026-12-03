package br.com.logibot.engine.program

import br.com.logibot.engine.TestLevels
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.GIRAR_DIR
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.ActionCommand.SOLTAR
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class ProgramJsonTest {

    companion object {
        @JvmStatic
        fun ids() = TestLevels.ACT1_IDS
    }

    @Test
    fun `le body e op aninhados (a1-06)`() {
        val p = TestLevels.act1("a1-06").referenceSolution
        val four = Repeat(4, listOf(Act(ANDAR)))
        assertEquals(
            Program.of(Repeat(2, listOf(Act(PEGAR), four, Act(SOLTAR), Act(GIRAR_DIR), Act(GIRAR_DIR), four))),
            p,
        )
        assertEquals(9, p.slots)
        assertEquals(setOf(Concept.LOOP), p.concepts())
    }

    @ParameterizedTest
    @MethodSource("ids")
    fun `ida e volta preserva o programa`(id: String) {
        val p = TestLevels.act1(id).referenceSolution
        assertEquals(p, ProgramJson.decodeFromString(ProgramJson.encodeToString(p)))
    }

    @Test
    fun `funcoes, SE e REPETIR_ATE com acento`() {
        val text = """
            {"main": ["F1", {"op":"SE","cond":"ESFERA_À_FRENTE","then":["PEGAR"],"else":["F2"]}],
             "functions": {"F1": [{"op":"REPETIR_ATÉ","cond":"CAMINHO_LIVRE","body":["GIRAR_DIR"]}], "F2": ["ANDAR"]}}
        """.trimIndent()
        val p = ProgramJson.decodeFromString(text)
        assertEquals(listOf(Call(1), IfElse(Condition.ESFERA_A_FRENTE, listOf(Act(PEGAR)), listOf(Call(2)))), p.main)
        assertEquals(listOf(RepeatUntil(Condition.CAMINHO_LIVRE, listOf(Act(GIRAR_DIR)))), p.functions[1])
        assertEquals(7, p.slots)
        assertEquals(setOf(Concept.FUNCTION, Concept.CONDITIONAL, Concept.LOOP), p.concepts())
        assertEquals(p, ProgramJson.decodeFromString(ProgramJson.encodeToString(p)))
    }

    @Test
    fun `erros de formato`() {
        assertThrows<ProgramFormatException> { ProgramJson.decodeFromString("""["VOAR"]""") }
        assertThrows<ProgramFormatException> { ProgramJson.decodeFromString("""["REPETIR"]""") }
        assertThrows<ProgramFormatException> { ProgramJson.decodeFromString("""[{"op":"REPETIR","n":1,"body":[]}]""") }
        assertThrows<ProgramFormatException> { ProgramJson.decodeFromString("""[{"op":"SE","then":[]}]""") }
    }

    @Test
    fun `texto legivel em pt e en`() {
        val p = TestLevels.act1("a1-04").referenceSolution
        assertEquals("PEGAR, REPETIR 9 { ANDAR }, SOLTAR", ProgramText.format(p))
        assertEquals("PICK_UP, REPEAT 9 { WALK }, DROP", ProgramText.format(p, "en"))
    }

    @Test
    fun `blockAt segue o caminho`() {
        val p = TestLevels.act1("a1-06").referenceSolution
        assertEquals(Act(ANDAR), p.blockAt(BlockPath(0, listOf(0, 1, 0))))
        assertEquals(Act(SOLTAR), p.blockAt(BlockPath(0, listOf(0, 2))))
    }
}
