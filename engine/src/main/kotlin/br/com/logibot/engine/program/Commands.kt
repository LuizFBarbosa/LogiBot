package br.com.logibot.engine.program

import java.text.Normalizer

/** Comandos de ação: cada um gasta exatamente 1 tick. */
enum class ActionCommand {
    ANDAR, GIRAR_ESQ, GIRAR_DIR, PEGAR, SOLTAR, ACIONAR;

    val isTurn: Boolean get() = this == GIRAR_ESQ || this == GIRAR_DIR
}

/** Conceitos sujeitos ao portão do :levelcheck (regra A.9). Outros rótulos de `teaches` são pedagógicos. */
enum class Concept(val jsonName: String) {
    LOOP("loop"), FUNCTION("function"), CONDITIONAL("conditional");

    companion object {
        fun fromJson(name: String): Concept? = entries.firstOrNull { it.jsonName == name.trim().lowercase() }
    }
}

/** Itens da paleta (o que `allowedCommands` lista). Nomes pt/en usados na UI e no linter de dicas. */
enum class CommandType(
    val ptName: String,
    val enName: String,
    val action: ActionCommand? = null,
    val concepts: Set<Concept> = emptySet(),
) {
    ANDAR("ANDAR", "WALK", ActionCommand.ANDAR),
    GIRAR_ESQ("GIRAR_ESQ", "TURN_LEFT", ActionCommand.GIRAR_ESQ),
    GIRAR_DIR("GIRAR_DIR", "TURN_RIGHT", ActionCommand.GIRAR_DIR),
    PEGAR("PEGAR", "PICK_UP", ActionCommand.PEGAR),
    SOLTAR("SOLTAR", "DROP", ActionCommand.SOLTAR),
    ACIONAR("ACIONAR", "ACTIVATE", ActionCommand.ACIONAR),
    REPETIR("REPETIR", "REPEAT", concepts = setOf(Concept.LOOP)),
    REPETIR_ATE("REPETIR_ATÉ", "REPEAT_UNTIL", concepts = setOf(Concept.LOOP, Concept.CONDITIONAL)),
    SE("SE", "IF", concepts = setOf(Concept.CONDITIONAL)),
    F1("F1", "F1", concepts = setOf(Concept.FUNCTION)),
    F2("F2", "F2", concepts = setOf(Concept.FUNCTION)),
    F3("F3", "F3", concepts = setOf(Concept.FUNCTION));

    fun displayName(language: String): String = if (language.startsWith("en")) enName else ptName

    companion object {
        /** Aceita variações com/sem acento e caixa ("REPETIR_ATÉ" == "repetir_ate"). */
        fun fromJson(name: String): CommandType? {
            val n = normalizeToken(name)
            return entries.firstOrNull { it.name == n }
        }

        fun of(action: ActionCommand): CommandType = entries.first { it.action == action }

        fun function(index: Int): CommandType = when (index) {
            1 -> F1; 2 -> F2; 3 -> F3
            else -> throw IllegalArgumentException("função inválida: F$index")
        }
    }
}

/** Sensores usados por SE e REPETIR_ATÉ (Ato 3). */
enum class Condition {
    ESFERA_A_FRENTE, CAMINHO_LIVRE, CANO_CHEIO, COR_AZUL, COR_VERMELHO, COR_VERDE, PILHA_VAZIA;

    companion object {
        fun fromJson(name: String): Condition? {
            val n = normalizeToken(name)
            return entries.firstOrNull { it.name == n }
        }
    }
}

/** Remove acentos, espaços nas pontas e põe em maiúsculas. */
internal fun normalizeToken(s: String): String =
    Normalizer.normalize(s.trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").uppercase()
