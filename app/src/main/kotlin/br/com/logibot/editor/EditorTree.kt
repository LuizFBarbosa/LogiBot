package br.com.logibot.editor

import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.Block
import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.program.Call
import br.com.logibot.engine.program.Condition
import br.com.logibot.engine.program.IfElse
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.Repeat
import br.com.logibot.engine.program.RepeatUntil

enum class NodeKind { ACTION, REPEAT, REPEAT_UNTIL, IF, CALL }

/**
 * Bloco do editor com identidade estável ([id]): seleção, cursor e breakpoints sobrevivem a
 * inserções, remoções e movimentos. Contêineres têm listas filhas em [branches]
 * (REPETIR: 1 — corpo; SE: 2 — então/senão).
 */
data class Node(
    val id: Long,
    val kind: NodeKind,
    val action: ActionCommand? = null,
    val times: Int = DEFAULT_TIMES,
    val condition: Condition? = null,
    val function: Int = 0,
    val branches: List<List<Node>> = emptyList(),
) {
    val isContainer: Boolean get() = kind == NodeKind.REPEAT || kind == NodeKind.REPEAT_UNTIL || kind == NodeKind.IF

    companion object {
        const val DEFAULT_TIMES = 2
        const val MIN_TIMES = 2
        const val MAX_TIMES = 9
    }
}

/**
 * Ponto de inserção: lista da função [function] (0 = principal) — na raiz se [parent] for null,
 * ou no ramo [branch] do contêiner [parent] — na posição [index].
 */
data class InsertPoint(val function: Int, val parent: Long?, val branch: Int, val index: Int)

/** O que pode ser criado a partir da paleta. */
sealed interface NewBlock {
    data class Action(val command: ActionCommand) : NewBlock
    data object RepeatN : NewBlock
    data class RepeatUntilCond(val condition: Condition = Condition.CAMINHO_LIVRE) : NewBlock
    data class IfCond(val condition: Condition = Condition.ESFERA_A_FRENTE) : NewBlock
    data class CallFn(val function: Int) : NewBlock
}

/**
 * Árvore imutável do programa sendo editado: [roots] tem as listas da principal (0) e de F1..F3.
 * Todas as operações são puras e devolvem uma nova árvore.
 */
data class EditorTree(val roots: Map<Int, List<Node>> = mapOf(0 to emptyList()), val nextId: Long = 1) {

    fun list(function: Int): List<Node> = roots[function].orEmpty()

    fun toProgram(): Program {
        fun conv(ns: List<Node>): List<Block> = ns.map { n ->
            when (n.kind) {
                NodeKind.ACTION -> Act(n.action!!)
                NodeKind.REPEAT -> Repeat(n.times, conv(n.branches[0]))
                NodeKind.REPEAT_UNTIL -> RepeatUntil(n.condition!!, conv(n.branches[0]))
                NodeKind.IF -> IfElse(n.condition!!, conv(n.branches[0]), conv(n.branches[1]))
                NodeKind.CALL -> Call(n.function)
            }
        }
        val fns = roots.filterKeys { it != 0 }.filterValues { it.isNotEmpty() }.mapValues { conv(it.value) }
        return Program(conv(list(0)), fns)
    }

    // ---------- consultas ----------

    fun find(id: Long): Node? = locate(id)?.let { (p, _) -> listAt(p)?.getOrNull(p.index) }

    /** Onde o bloco [id] está (lista + índice). */
    fun locate(id: Long): Pair<InsertPoint, Node>? {
        for ((fn, list) in roots) {
            fun search(ns: List<Node>, parent: Long?, branch: Int): Pair<InsertPoint, Node>? {
                ns.forEachIndexed { i, n ->
                    if (n.id == id) return InsertPoint(fn, parent, branch, i) to n
                    n.branches.forEachIndexed { b, child -> search(child, n.id, b)?.let { return it } }
                }
                return null
            }
            search(list, null, 0)?.let { return it }
        }
        return null
    }

    fun listAt(p: InsertPoint): List<Node>? {
        if (p.parent == null) return list(p.function)
        return find(p.parent)?.branches?.getOrNull(p.branch)
    }

    /** Caminho do motor (para programCounter/breakpoints). SENÃO continua a numeração do ENTÃO. */
    fun pathOf(id: Long): BlockPath? {
        for ((fn, list) in roots) {
            fun search(ns: List<Node>, prefix: List<Int>, offset: Int): List<Int>? {
                ns.forEachIndexed { i, n ->
                    val here = prefix + (offset + i)
                    if (n.id == id) return here
                    var off = 0
                    n.branches.forEach { child ->
                        search(child, here, off)?.let { return it }
                        off += child.size
                    }
                }
                return null
            }
            search(list, emptyList(), 0)?.let { return BlockPath(fn, it) }
        }
        return null
    }

    /** Bloco no caminho do motor. */
    fun idAt(path: BlockPath): Long? {
        var ns: List<Node> = list(path.function)
        var node: Node? = null
        for ((k, raw) in path.indices.withIndex()) {
            val flat = if (node == null) ns else node.branches.flatten()
            node = flat.getOrNull(raw) ?: return null
            if (k == path.indices.lastIndex) return node.id
            ns = flat
        }
        return null
    }

    /** O bloco [ancestor] contém (ou é) [id]? */
    fun isWithin(id: Long, ancestor: Long): Boolean {
        val a = find(ancestor) ?: return false
        fun has(n: Node): Boolean = n.id == id || n.branches.any { b -> b.any(::has) }
        return has(a)
    }

    // ---------- edição ----------

    fun create(b: NewBlock): Pair<EditorTree, Node> {
        val id = nextId
        val node = when (b) {
            is NewBlock.Action -> Node(id, NodeKind.ACTION, action = b.command)
            NewBlock.RepeatN -> Node(id, NodeKind.REPEAT, branches = listOf(emptyList()))
            is NewBlock.RepeatUntilCond -> Node(id, NodeKind.REPEAT_UNTIL, condition = b.condition, branches = listOf(emptyList()))
            is NewBlock.IfCond -> Node(id, NodeKind.IF, condition = b.condition, branches = listOf(emptyList(), emptyList()))
            is NewBlock.CallFn -> Node(id, NodeKind.CALL, function = b.function)
        }
        return copy(nextId = id + 1) to node
    }

    fun insert(p: InsertPoint, node: Node): EditorTree? {
        val target = listAt(p) ?: return null
        val idx = p.index.coerceIn(0, target.size)
        return replaceList(p, target.toMutableList().apply { add(idx, node) })
    }

    fun remove(id: Long): EditorTree? {
        val (p, _) = locate(id) ?: return null
        val list = listAt(p)!!.toMutableList().apply { removeAt(p.index) }
        return replaceList(p, list)
    }

    /** Move [id] para [to]. Retorna null se for para dentro de si mesmo. */
    fun move(id: Long, to: InsertPoint): EditorTree? {
        if (to.parent != null && isWithin(to.parent, id)) return null
        val (from, node) = locate(id) ?: return null
        val removed = remove(id) ?: return null
        val sameList = from.function == to.function && from.parent == to.parent && from.branch == to.branch
        val adjusted = if (sameList && from.index < to.index) to.copy(index = to.index - 1) else to
        return removed.insert(adjusted, node)
    }

    fun update(id: Long, transform: (Node) -> Node): EditorTree? {
        val (p, n) = locate(id) ?: return null
        val list = listAt(p)!!.toMutableList().apply { set(p.index, transform(n)) }
        return replaceList(p, list)
    }

    private fun replaceList(p: InsertPoint, newList: List<Node>): EditorTree? {
        if (p.parent == null) return copy(roots = roots + (p.function to newList))
        val fnList = list(p.function)
        fun rebuild(ns: List<Node>): List<Node> = ns.map { n ->
            if (n.id == p.parent) n.copy(branches = n.branches.mapIndexed { b, l -> if (b == p.branch) newList else l })
            else if (n.branches.isEmpty()) n
            else n.copy(branches = n.branches.map(::rebuild))
        }
        return copy(roots = roots + (p.function to rebuild(fnList)))
    }

    companion object {
        fun fromProgram(program: Program): EditorTree {
            var next = 1L
            fun conv(bs: List<Block>): List<Node> = bs.map { b ->
                val id = next++
                when (b) {
                    is Act -> Node(id, NodeKind.ACTION, action = b.command)
                    is Repeat -> Node(id, NodeKind.REPEAT, times = b.times, branches = listOf(conv(b.body)))
                    is RepeatUntil -> Node(id, NodeKind.REPEAT_UNTIL, condition = b.condition, branches = listOf(conv(b.body)))
                    is IfElse -> Node(id, NodeKind.IF, condition = b.condition, branches = listOf(conv(b.then), conv(b.otherwise)))
                    is Call -> Node(id, NodeKind.CALL, function = b.function)
                }
            }
            val roots = mutableMapOf(0 to conv(program.main))
            program.functions.forEach { (fn, body) -> roots[fn] = conv(body) }
            return EditorTree(roots, next)
        }
    }
}
