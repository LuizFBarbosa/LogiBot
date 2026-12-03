package br.com.logibot.levelcheck

import br.com.logibot.engine.level.Level
import br.com.logibot.engine.level.LevelParser
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.Block
import br.com.logibot.engine.program.Call
import br.com.logibot.engine.program.CommandType
import br.com.logibot.engine.program.IfElse
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.Repeat
import br.com.logibot.engine.program.RepeatUntil

/**
 * Linter de dicas (seção 10 + regra A.8).
 * - Tokeniza o texto; nomes de comando (pt ou en, conforme o idioma) somam na sequência.
 * - `?`, `{`, `}` e qualquer palavra comum QUEBRAM a sequência; números e pontuação são neutros.
 * - Máximo de 3 nomes de comando consecutivos.
 * - A sequência de comandos citados não pode ser igual à da referenceSolution.
 * - 3 dicas em cada idioma (pt e en).
 * "SE"/"IF" só contam em MAIÚSCULAS ("se" é palavra comum em português).
 */
object HintLinter {
    const val MAX_CONSECUTIVE = 3

    private val TOKEN = Regex("""[?{}]|[\p{L}\p{N}_]+""")
    private val vocabPt: Set<String> = CommandType.entries.map { it.ptName }.toSet() + "SENÃO"
    private val vocabEn: Set<String> = CommandType.entries.map { it.enName }.toSet() + "ELSE"
    private val caseSensitive = setOf("SE", "IF")

    /** Tokens classificados: nome do comando, ou null quando o token quebra a sequência. */
    fun classify(text: String, language: String): List<String?> {
        val vocab = if (language.startsWith("en")) vocabEn else vocabPt
        return TOKEN.findAll(text).mapNotNull { m ->
            val tok = m.value
            when {
                tok == "?" || tok == "{" || tok == "}" -> BREAK
                tok.all { it.isDigit() } -> null // neutro
                else -> {
                    val up = tok.uppercase()
                    if (up in vocab && (up !in caseSensitive || tok == up)) up else BREAK
                }
            }
        }.map { if (it === BREAK) null else it }.toList()
    }

    fun maxConsecutive(text: String, language: String): Int {
        var best = 0; var run = 0
        for (t in classify(text, language)) {
            run = if (t == null) 0 else run + 1
            best = maxOf(best, run)
        }
        return best
    }

    fun commandsMentioned(text: String, language: String): List<String> = classify(text, language).filterNotNull()

    fun referenceTokens(program: Program, language: String): List<String> {
        val en = language.startsWith("en")
        val out = ArrayList<String>()
        fun visit(blocks: List<Block>) {
            for (b in blocks) when (b) {
                is Act -> out += CommandType.of(b.command).displayName(language)
                is Call -> out += "F${b.function}"
                is Repeat -> { out += CommandType.REPETIR.displayName(language); visit(b.body) }
                is RepeatUntil -> { out += CommandType.REPETIR_ATE.displayName(language); visit(b.body) }
                is IfElse -> {
                    out += CommandType.SE.displayName(language); visit(b.then)
                    out += if (en) "ELSE" else "SENÃO"; visit(b.otherwise)
                }
            }
        }
        visit(program.main)
        program.functions.toSortedMap().values.forEach(::visit)
        return out
    }

    /** Erros do linter para uma fase (lista vazia = ok). */
    fun lint(level: Level): List<String> {
        val errors = mutableListOf<String>()
        for ((lang, hints) in listOf("pt" to level.hints.pt, "en" to level.hints.en)) {
            if (hints.size != LevelParser.HINTS_PER_LANGUAGE) errors += "dicas $lang: esperado ${LevelParser.HINTS_PER_LANGUAGE}, há ${hints.size}"
            val ref = referenceTokens(level.referenceSolution, lang)
            hints.forEachIndexed { i, h ->
                val n = maxConsecutive(h, lang)
                if (n > MAX_CONSECUTIVE) errors += "dica $lang #${i + 1}: $n nomes de comando seguidos (máx. $MAX_CONSECUTIVE): \"$h\""
                if (ref.size >= 2 && commandsMentioned(h, lang) == ref) errors += "dica $lang #${i + 1} equivale à referenceSolution: \"$h\""
            }
        }
        return errors
    }

    private val BREAK = String(charArrayOf('\u0000'))
}
