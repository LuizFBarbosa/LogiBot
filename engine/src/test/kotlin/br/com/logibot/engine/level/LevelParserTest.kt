package br.com.logibot.engine.level

import br.com.logibot.engine.Direction
import br.com.logibot.engine.Pos
import br.com.logibot.engine.TestLevels
import br.com.logibot.engine.TestLevels.android
import br.com.logibot.engine.TestLevels.receiver
import br.com.logibot.engine.TestLevels.sphere
import br.com.logibot.engine.program.CommandType
import br.com.logibot.engine.program.Concept
import br.com.logibot.engine.world.Tile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LevelParserTest {

    private val ok = listOf(android(0, 1), sphere(2, 1), receiver(5, 1)).joinToString(",")
    private val tiles = listOf("######", "......", "######")

    private fun errorsOf(json: String): List<String> = assertThrows<LevelFormatException> { LevelParser.parse(json) }.errors

    @Test
    fun `carrega a fase a1-01 da especificacao`() {
        val l = TestLevels.act1("a1-01")
        assertEquals("a1-01", l.id)
        assertEquals("A Primeira Faísca", l.title.pt)
        assertEquals(6, l.grid.width)
        assertEquals(Tile.WALL, l.grid[0, 0])
        assertEquals(Tile.WALL, l.grid[-1, 1]) // fora do grid = parede
        assertEquals(Pos(0, 1), l.initialWorld.robots.single().pos)
        assertEquals(Direction.E, l.initialWorld.robots.single().dir)
        assertEquals(setOf(CommandType.ANDAR, CommandType.PEGAR, CommandType.SOLTAR), l.allowedCommands)
        assertEquals(PredictMode.SPHERE_FINAL_TILE, l.predict.mode)
        assertEquals(30, l.energyBudget)
        assertEquals(emptySet<Concept>(), l.gatedConcepts) // "sequence" é só rótulo
        assertEquals(setOf(Concept.LOOP), TestLevels.act1("a1-08").gatedConcepts) // "rail" é só rótulo
    }

    @Test
    fun `energyBudget padrao e max(30, 4 x parTicks)`() {
        val json = TestLevels.json(tiles, ok, parTicks = 20).replace("\"energyBudget\": 100,", "")
        assertEquals(80, LevelParser.parse(json).energyBudget)
    }

    @Test
    fun `grid inconsistente`() {
        val e = errorsOf(TestLevels.json(tiles, ok).replace("\"h\": 3", "\"h\": 4"))
        assertTrue(e.any { "grid.h" in it }, "$e")
    }

    @Test
    fun `entidades em lugar invalido ou sobrepostas`() {
        val e = errorsOf(TestLevels.json(tiles, listOf(android(0, 0), sphere(2, 1), sphere(2, 1), receiver(5, 1)).joinToString(",")))
        assertTrue(e.any { "(android): deve estar em chão" in it }, "$e")
        assertTrue(e.any { "já ocupado" in it }, "$e")
    }

    @Test
    fun `comandos desconhecidos ou fora do permitido`() {
        val e1 = errorsOf(TestLevels.json(tiles, ok, allowed = listOf("ANDAR", "VOAR")))
        assertTrue(e1.any { "VOAR" in it }, "$e1")
        val e2 = errorsOf(TestLevels.json(tiles, ok, allowed = listOf("ANDAR")))
        assertTrue(e2.any { "fora de allowedCommands" in it }, "$e2") // referência usa GIRAR_DIR
    }

    @Test
    fun `REPETIR com n fora de 2 a 9 e invalido`() {
        val e = errorsOf(TestLevels.json(tiles, ok, reference = """[{"op":"REPETIR","n":10,"body":["GIRAR_DIR"]}]"""))
        assertTrue(e.any { "fora de 2..9" in it }, "$e")
    }

    @Test
    fun `objetivo com receptor inexistente e ids repetidos`() {
        val e = errorsOf(TestLevels.json(tiles, listOf(android(0, 1), receiver(4, 1), receiver(5, 1)).joinToString(","), goal = listOf("r9")))
        assertTrue(e.any { "'r9' não é receptor" in it }, "$e")
        assertTrue(e.any { "repetido" in it }, "$e")
    }

    @Test
    fun `teaches loop exige REPETIR disponivel`() {
        val e = errorsOf(TestLevels.json(tiles, ok, allowed = listOf("ANDAR", "GIRAR_DIR"), teaches = listOf("loop")))
        assertTrue(e.any { "teaches 'loop'" in it }, "$e")
    }

    @Test
    fun `dicas precisam de 3 por idioma`() {
        val e = errorsOf(TestLevels.json(tiles, ok).replace("\"en\": [\"a\", \"b\", \"c\"]", "\"en\": [\"a\"]"))
        assertTrue(e.any { "hints.en" in it }, "$e")
    }

    @Test
    fun `campo desconhecido e rejeitado`() {
        val e = errorsOf(TestLevels.json(tiles, ok).replace("\"schema\": 1,", "\"schema\": 1, \"extra\": true,"))
        assertTrue(e.single().startsWith("JSON inválido"))
    }

    @Test
    fun `hash ignora espacos mas muda com o conteudo`() {
        val a = TestLevels.json(tiles, ok)
        assertEquals(LevelHash.of(a), LevelHash.of(a.replace("\n", " ").replace("  ", " ")))
        assertNotEquals(LevelHash.of(a), LevelHash.of(a.replace("\"memorySlots\": 50", "\"memorySlots\": 51")))
    }
}
