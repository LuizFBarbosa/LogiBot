package br.com.logibot.levelcheck

import br.com.logibot.engine.level.Level
import br.com.logibot.engine.level.LevelParser
import java.io.File

object Fixtures {
    fun assetsDir(): File = File(System.getProperty("logibot.assetsDir") ?: "../app/src/main/assets")

    fun act1(id: String): Level = LevelParser.parse(File(assetsDir(), "levels/ch${id[1]}/$id.json").readText())


    /** Todas as fases dos assets (o nome é histórico: hoje cobre os três atos). */
    val ACT1_IDS: List<String> by lazy {
        java.io.File(assetsDir(), "levels").walkTopDown().filter { it.extension == "json" }.map { it.nameWithoutExtension }.sorted().toList()
    }

    /** Fase mínima em JSON. [entities] = conteúdo do array. */
    fun json(
        id: String,
        tiles: List<String>,
        entities: String,
        reference: String,
        parSlots: Int,
        parTicks: Int,
        memorySlots: Int,
        allowed: List<String> = listOf("ANDAR", "GIRAR_ESQ", "GIRAR_DIR", "PEGAR", "SOLTAR", "REPETIR"),
        teaches: List<String> = emptyList(),
        goal: List<String> = listOf("r1"),
        energyBudget: Int = 100,
        hintsPt: List<String> = listOf("Observe o caminho.", "Pense em repetir.", "Estrutura: PEGAR, ?, SOLTAR."),
        hintsEn: List<String> = listOf("Look at the path.", "Think about repeating.", "Structure: pick up, ?, drop."),
        order: Int = 1,
    ): String {
        fun list(xs: List<String>) = xs.joinToString(",") { "\"$it\"" }
        return """
            {
              "schema": 1, "id": "$id", "chapter": 1, "order": $order,
              "title": {"pt": "T", "en": "T"},
              "teaches": [${list(teaches)}],
              "grid": {"w": ${tiles[0].length}, "h": ${tiles.size}, "tiles": [${list(tiles)}]},
              "entities": [$entities],
              "goal": {"allActive": [${list(goal)}]},
              "allowedCommands": [${list(allowed)}],
              "memorySlots": $memorySlots, "parSlots": $parSlots, "parTicks": $parTicks, "energyBudget": $energyBudget,
              "referenceSolution": $reference,
              "hints": {"pt": [${list(hintsPt)}], "en": [${list(hintsEn)}]}
            }
        """.trimIndent()
    }

    fun level(json: String): Level = LevelParser.parse(json)

    const val CORRIDOR_ENTITIES =
        """{"type":"android","x":0,"y":1,"dir":"E"},{"type":"sphere","x":1,"y":1},{"type":"receiver","x":10,"y":1,"id":"r1"}"""
    val CORRIDOR_11 = listOf("###########", "...........", "###########")
}
