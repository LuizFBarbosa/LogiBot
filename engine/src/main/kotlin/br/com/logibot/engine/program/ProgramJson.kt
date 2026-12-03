package br.com.logibot.engine.program

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

class ProgramFormatException(message: String) : IllegalArgumentException(message)

/**
 * Formato JSON de programas (regra A.5):
 * - comandos simples são strings: "ANDAR", "F1";
 * - contêineres são objetos: {"op":"REPETIR","n":4,"body":[...]},
 *   {"op":"REPETIR_ATE","cond":"...","body":[...]}, {"op":"SE","cond":"...","then":[...],"else":[...]};
 * - programa = lista (só principal) ou {"main":[...],"functions":{"F1":[...]}}.
 */
object ProgramJson {

    fun parse(element: JsonElement): Program = when (element) {
        is JsonArray -> Program(parseBlocks(element, "main"))
        is JsonObject -> {
            val main = element["main"] as? JsonArray ?: throw ProgramFormatException("programa precisa de \"main\" (lista)")
            val fnObj = element["functions"]
            val functions = when (fnObj) {
                null -> emptyMap()
                is JsonObject -> fnObj.entries.associate { (name, body) ->
                    val idx = functionIndex(name) ?: throw ProgramFormatException("função inválida: '$name'")
                    val arr = body as? JsonArray ?: throw ProgramFormatException("corpo de $name deve ser lista")
                    idx to parseBlocks(arr, name)
                }
                else -> throw ProgramFormatException("\"functions\" deve ser objeto")
            }
            Program(parseBlocks(main, "main"), functions)
        }
        else -> throw ProgramFormatException("programa deve ser lista ou objeto")
    }

    fun decodeFromString(text: String): Program = parse(Json.parseToJsonElement(text))

    fun encodeToString(program: Program): String = encode(program).toString()

    fun encode(program: Program): JsonElement {
        if (program.functions.isEmpty()) return encodeBlocks(program.main)
        return buildJsonObject {
            put("main", encodeBlocks(program.main))
            put("functions", buildJsonObject {
                program.functions.toSortedMap().forEach { (i, body) -> put("F$i", encodeBlocks(body)) }
            })
        }
    }

    private fun parseBlocks(array: JsonArray, where: String): List<Block> =
        array.mapIndexed { i, e -> parseBlock(e, "$where[$i]") }

    private fun parseBlock(e: JsonElement, where: String): Block {
        if (e is JsonPrimitive && e.isString) {
            val n = normalizeToken(e.content)
            functionIndex(n)?.let { return Call(it) }
            val type = CommandType.fromJson(n) ?: throw ProgramFormatException("$where: comando desconhecido '${e.content}'")
            val action = type.action
                ?: throw ProgramFormatException("$where: '${e.content}' é um contêiner; use um objeto {\"op\": ...}")
            return Act(action)
        }
        val o = e as? JsonObject ?: throw ProgramFormatException("$where: bloco deve ser string ou objeto")
        val op = (o["op"] as? JsonPrimitive)?.content?.let(::normalizeToken)
            ?: throw ProgramFormatException("$where: objeto sem \"op\"")
        return when (op) {
            "REPETIR" -> {
                val n = (o["n"] as? JsonPrimitive)?.intOrNull ?: throw ProgramFormatException("$where: REPETIR precisa de \"n\" inteiro")
                if (n !in 2..9) throw ProgramFormatException("$where: REPETIR n=$n fora de 2..9")
                Repeat(n, body(o, "body", where, required = true))
            }
            "REPETIR_ATE" -> RepeatUntil(cond(o, where), body(o, "body", where, required = true))
            "SE" -> IfElse(cond(o, where), body(o, "then", where, required = true), body(o, "else", where, required = false))
            else -> throw ProgramFormatException("$where: op desconhecido '$op'")
        }
    }

    private fun body(o: JsonObject, key: String, where: String, required: Boolean): List<Block> {
        val v = o[key] ?: if (required) throw ProgramFormatException("$where: falta \"$key\"") else return emptyList()
        val arr = v as? JsonArray ?: throw ProgramFormatException("$where: \"$key\" deve ser lista")
        return parseBlocks(arr, "$where.$key")
    }

    private fun cond(o: JsonObject, where: String): Condition {
        val raw = (o["cond"] as? JsonPrimitive)?.content ?: throw ProgramFormatException("$where: falta \"cond\"")
        return Condition.fromJson(raw) ?: throw ProgramFormatException("$where: condição desconhecida '$raw'")
    }

    private fun functionIndex(name: String): Int? = when (normalizeToken(name)) {
        "F1" -> 1; "F2" -> 2; "F3" -> 3
        else -> null
    }

    private fun encodeBlocks(blocks: List<Block>): JsonArray = buildJsonArray {
        blocks.forEach { add(encodeBlock(it)) }
    }

    private fun encodeBlock(b: Block): JsonElement = when (b) {
        is Act -> JsonPrimitive(b.command.name)
        is Call -> JsonPrimitive("F${b.function}")
        is Repeat -> buildJsonObject { put("op", "REPETIR"); put("n", b.times); put("body", encodeBlocks(b.body)) }
        is RepeatUntil -> buildJsonObject { put("op", "REPETIR_ATE"); put("cond", b.condition.name); put("body", encodeBlocks(b.body)) }
        is IfElse -> buildJsonObject {
            put("op", "SE"); put("cond", b.condition.name)
            put("then", encodeBlocks(b.then)); put("else", encodeBlocks(b.otherwise))
        }
    }
}

/** Texto compacto e legível ("PEGAR, REPETIR 4 { ANDAR }, SOLTAR") para relatórios e acessibilidade. */
object ProgramText {
    fun format(program: Program, language: String = "pt"): String {
        val main = formatBlocks(program.main, language)
        if (program.functions.isEmpty()) return main
        return buildString {
            append(main)
            program.functions.toSortedMap().forEach { (i, body) -> append(" | F").append(i).append(": ").append(formatBlocks(body, language)) }
        }
    }

    fun formatBlocks(blocks: List<Block>, language: String = "pt"): String =
        blocks.joinToString(", ") { formatBlock(it, language) }

    private fun formatBlock(b: Block, lang: String): String = when (b) {
        is Act -> CommandType.of(b.command).displayName(lang)
        is Call -> "F${b.function}"
        is Repeat -> "${CommandType.REPETIR.displayName(lang)} ${b.times} { ${formatBlocks(b.body, lang)} }"
        is RepeatUntil -> "${CommandType.REPETIR_ATE.displayName(lang)} ${b.condition.name} { ${formatBlocks(b.body, lang)} }"
        is IfElse -> {
            val elseWord = if (lang.startsWith("en")) "ELSE" else "SENÃO"
            "${CommandType.SE.displayName(lang)} ${b.condition.name} { ${formatBlocks(b.then, lang)} } $elseWord { ${formatBlocks(b.otherwise, lang)} }"
        }
    }
}
