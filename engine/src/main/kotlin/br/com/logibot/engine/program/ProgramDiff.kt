package br.com.logibot.engine.program

import java.util.Base64

/** Um bloco da comparação Atual × Melhor. */
data class DiffToken(val text: String, val kind: Kind) {
    enum class Kind { SAME, ONLY_LEFT, ONLY_RIGHT }
}

/**
 * Diff de blocos entre dois programas (seção 8): tokens achatados em pré-ordem
 * ("REPETIR 4", "{", "ANDAR", "}", "F1: ..."), alinhados por LCS.
 */
object ProgramDiff {

    fun tokens(p: Program, language: String = "pt"): List<String> {
        val out = ArrayList<String>()
        fun visit(bs: List<Block>) {
            for (b in bs) when (b) {
                is Act -> out += CommandType.of(b.command).displayName(language)
                is Call -> out += "F${b.function}"
                is Repeat -> { out += "${CommandType.REPETIR.displayName(language)} ${b.times}"; out += "{"; visit(b.body); out += "}" }
                is RepeatUntil -> { out += "${CommandType.REPETIR_ATE.displayName(language)} ${b.condition.name}"; out += "{"; visit(b.body); out += "}" }
                is IfElse -> {
                    out += "${CommandType.SE.displayName(language)} ${b.condition.name}"; out += "{"; visit(b.then); out += "}"
                    out += if (language.startsWith("en")) "ELSE" else "SENÃO"; out += "{"; visit(b.otherwise); out += "}"
                }
            }
        }
        visit(p.main)
        p.functions.toSortedMap().forEach { (i, body) -> out += "F$i:"; visit(body) }
        return out
    }

    /** Retorna (esquerda anotada, direita anotada). */
    fun diff(left: Program, right: Program, language: String = "pt"): Pair<List<DiffToken>, List<DiffToken>> {
        val a = tokens(left, language)
        val b = tokens(right, language)
        val lcs = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
        val l = ArrayList<DiffToken>(); val r = ArrayList<DiffToken>()
        var i = 0; var j = 0
        while (i < a.size && j < b.size) {
            when {
                a[i] == b[j] -> { l += DiffToken(a[i], DiffToken.Kind.SAME); r += DiffToken(b[j], DiffToken.Kind.SAME); i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> { l += DiffToken(a[i], DiffToken.Kind.ONLY_LEFT); i++ }
                else -> { r += DiffToken(b[j], DiffToken.Kind.ONLY_RIGHT); j++ }
            }
        }
        while (i < a.size) l += DiffToken(a[i++], DiffToken.Kind.ONLY_LEFT)
        while (j < b.size) r += DiffToken(b[j++], DiffToken.Kind.ONLY_RIGHT)
        return l to r
    }
}

/**
 * Código curto para compartilhar um programa (modelo pronto para o futuro, seção 8):
 * "LB1." + Base64 URL-safe do JSON do programa. Sem rede: o jogador copia e cola.
 */
object ProgramShareCode {
    private const val PREFIX = "LB1."

    fun encode(p: Program): String =
        PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(ProgramJson.encodeToString(p).toByteArray(Charsets.UTF_8))

    fun decode(code: String): Program {
        require(code.startsWith(PREFIX)) { "código de programa inválido" }
        val json = String(Base64.getUrlDecoder().decode(code.removePrefix(PREFIX)), Charsets.UTF_8)
        return ProgramJson.decodeFromString(json)
    }
}
