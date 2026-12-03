package br.com.logibot.engine

import br.com.logibot.engine.level.Level
import br.com.logibot.engine.level.LevelParser
import java.io.File

/** Fábrica de fases mínimas para testes + acesso às fases reais em assets. */
object TestLevels {
    val ALL_COMMANDS = listOf("ANDAR", "GIRAR_ESQ", "GIRAR_DIR", "PEGAR", "SOLTAR", "ACIONAR", "REPETIR", "REPETIR_ATE", "SE", "F1", "F2", "F3")

    /**
     * @param entities conteúdo do array JSON `entities` (sem colchetes).
     */
    fun json(
        tiles: List<String>,
        entities: String,
        goal: List<String> = listOf("r1"),
        allowed: List<String> = ALL_COMMANDS,
        memorySlots: Int = 50,
        energyBudget: Int = 100,
        reference: String = "[\"GIRAR_DIR\"]",
        teaches: List<String> = emptyList(),
        id: String = "test",
        parSlots: Int = 1,
        parTicks: Int = 1,
    ): String = """
        {
          "schema": 1, "id": "$id", "chapter": 1, "order": 1,
          "title": {"pt": "Teste", "en": "Test"},
          "teaches": [${teaches.joinToString(",") { "\"$it\"" }}],
          "grid": {"w": ${tiles[0].length}, "h": ${tiles.size}, "tiles": [${tiles.joinToString(",") { "\"$it\"" }}]},
          "entities": [$entities],
          "goal": {"allActive": [${goal.joinToString(",") { "\"$it\"" }}]},
          "allowedCommands": [${allowed.joinToString(",") { "\"$it\"" }}],
          "memorySlots": $memorySlots, "parSlots": $parSlots, "parTicks": $parTicks, "energyBudget": $energyBudget,
          "referenceSolution": $reference,
          "hints": {"pt": ["a", "b", "c"], "en": ["a", "b", "c"]}
        }
    """.trimIndent()

    fun level(
        tiles: List<String>,
        entities: String,
        goal: List<String> = listOf("r1"),
        memorySlots: Int = 50,
        energyBudget: Int = 100,
    ): Level = LevelParser.parse(json(tiles, entities, goal, memorySlots = memorySlots, energyBudget = energyBudget))

    fun android(x: Int, y: Int, dir: String = "E") = """{"type":"android","x":$x,"y":$y,"dir":"$dir"}"""
    fun sphere(x: Int, y: Int) = """{"type":"sphere","x":$x,"y":$y}"""
    fun receiver(x: Int, y: Int, id: String = "r1") = """{"type":"receiver","x":$x,"y":$y,"id":"$id"}"""

    fun assetsDir(): File = File(System.getProperty("logibot.assetsDir") ?: "../app/src/main/assets")

    fun act1(id: String): Level = LevelParser.parse(File(assetsDir(), "levels/ch${id[1]}/$id.json").readText())

    /** Todas as fases dos assets (lidas da pasta: fases novas entram sozinhas nos testes). */
    val ALL_IDS: List<String> by lazy {
        File(assetsDir(), "levels").walkTopDown().filter { it.extension == "json" }.map { it.nameWithoutExtension }.sorted().toList()
    }
    val ACT1_IDS: List<String> by lazy { ALL_IDS.filter { it.startsWith("a1-") } }
}
