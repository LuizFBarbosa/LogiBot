package br.com.logibot.engine.program

/** Nó da AST do programa visual. */
sealed interface Block

/** Comando de ação (1 tick). */
data class Act(val command: ActionCommand) : Block

/** REPETIR n { body } — n de 2 a 9 (validado no parser/editor). */
data class Repeat(val times: Int, val body: List<Block>) : Block

/** REPETIR_ATÉ cond { body } — testa a condição antes de cada volta. */
data class RepeatUntil(val condition: Condition, val body: List<Block>) : Block

/** SE cond { then } SENÃO { otherwise }. */
data class IfElse(val condition: Condition, val then: List<Block>, val otherwise: List<Block> = emptyList()) : Block

/** Chamada de função F1..F3. */
data class Call(val function: Int) : Block

/**
 * Caminho de um bloco: [function] (0 = principal, 1..3 = F1..F3) e índices aninhados.
 * Em SE, os filhos do SENÃO continuam a numeração após os do ENTÃO
 * (then.size + j), para o caminho ser uma lista simples de inteiros.
 */
data class BlockPath(val function: Int, val indices: List<Int>) {
    override fun toString(): String = (if (function == 0) "main" else "F$function") + indices.joinToString(",", "[", "]")
}

data class Program(val main: List<Block>, val functions: Map<Int, List<Block>> = emptyMap()) {

    /** Slots de memória = todos os blocos (contêineres, chamadas e corpos de funções incluídos). */
    val slots: Int get() = main.slotCount() + functions.values.sumOf { it.slotCount() }

    fun body(function: Int): List<Block> = if (function == 0) main else functions[function].orEmpty()

    fun commandTypes(): Set<CommandType> {
        val out = LinkedHashSet<CommandType>()
        fun visit(blocks: List<Block>) {
            for (b in blocks) when (b) {
                is Act -> out += CommandType.of(b.command)
                is Repeat -> { out += CommandType.REPETIR; visit(b.body) }
                is RepeatUntil -> { out += CommandType.REPETIR_ATE; visit(b.body) }
                is IfElse -> { out += CommandType.SE; visit(b.then); visit(b.otherwise) }
                is Call -> out += CommandType.function(b.function)
            }
        }
        visit(main)
        functions.values.forEach(::visit)
        return out
    }

    fun concepts(): Set<Concept> = commandTypes().flatMap { it.concepts }.toSet()

    fun blockAt(path: BlockPath): Block? {
        var list = body(path.function)
        var block: Block? = null
        for ((k, idx) in path.indices.withIndex()) {
            block = list.getOrNull(idx) ?: return null
            if (k < path.indices.lastIndex) list = block.children()
        }
        return block
    }

    companion object {
        val EMPTY = Program(emptyList())
        fun of(vararg blocks: Block): Program = Program(blocks.toList())
    }
}

fun Block.children(): List<Block> = when (this) {
    is Repeat -> body
    is RepeatUntil -> body
    is IfElse -> then + otherwise
    is Act, is Call -> emptyList()
}

fun Block.slotCount(): Int = when (this) {
    is Act, is Call -> 1
    is Repeat -> 1 + body.slotCount()
    is RepeatUntil -> 1 + body.slotCount()
    is IfElse -> 1 + then.slotCount() + otherwise.slotCount()
}

fun List<Block>.slotCount(): Int = sumOf { it.slotCount() }
