package br.com.logibot.levelcheck

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class HintLinterTest {

    companion object {
        @JvmStatic
        fun ids() = Fixtures.ACT1_IDS
    }

    @ParameterizedTest
    @MethodSource("ids")
    fun `dicas do Ato 1 passam no linter`(id: String) {
        assertEquals(emptyList<String>(), HintLinter.lint(Fixtures.act1(id)))
    }

    @Test
    fun `conta comandos consecutivos e quebra em interrogacao, chaves e palavras`() {
        assertEquals(2, HintLinter.maxConsecutive("Estrutura: PEGAR, REPETIR ? { ? }, SOLTAR.", "pt"))
        assertEquals(2, HintLinter.maxConsecutive("Estrutura: PEGAR, ANDAR ×?, GIRAR ?, ANDAR ×?", "pt"))
        assertEquals(4, HintLinter.maxConsecutive("PEGAR, ANDAR, ANDAR, SOLTAR", "pt"))
        assertEquals(1, HintLinter.maxConsecutive("PEGAR e depois SOLTAR", "pt"))
        // números são neutros: não quebram nem contam
        assertEquals(3, HintLinter.maxConsecutive("REPETIR 2 PEGAR SOLTAR", "pt"))
        // "se" minúsculo é palavra comum; nomes en só contam em textos en
        assertEquals(1, HintLinter.maxConsecutive("o desenho se repete; ANDAR", "pt"))
        assertEquals(0, HintLinter.maxConsecutive("WALK, WALK", "pt"))
        assertEquals(2, HintLinter.maxConsecutive("WALK, WALK", "en"))
    }

    @Test
    fun `mais de 3 comandos seguidos reprova`() {
        val lvl = Fixtures.level(
            Fixtures.json(
                "x", Fixtures.CORRIDOR_11, Fixtures.CORRIDOR_ENTITIES,
                """["PEGAR",{"op":"REPETIR","n":9,"body":["ANDAR"]},"SOLTAR"]""", 4, 11, 8,
                hintsPt = listOf("a", "b", "PEGAR, ANDAR, ANDAR, ANDAR, SOLTAR"),
            ),
        )
        val errors = HintLinter.lint(lvl)
        assertTrue(errors.single().contains("dica pt #3: 5 nomes de comando"), "$errors")
    }

    @Test
    fun `dica equivalente a referencia reprova mesmo com palavras no meio`() {
        val lvl = Fixtures.level(
            Fixtures.json(
                "x", listOf("####", "....", "####"),
                """{"type":"android","x":0,"y":1,"dir":"E"},{"type":"sphere","x":1,"y":1},{"type":"receiver","x":3,"y":1,"id":"r1"}""",
                """["PEGAR","ANDAR","SOLTAR"]""", 3, 3, 6,
                hintsEn = listOf("a", "b", "First PICK_UP, then WALK and finally DROP."),
            ),
        )
        val errors = HintLinter.lint(lvl)
        assertTrue(errors.single().contains("equivale à referenceSolution"), "$errors")
    }
}
