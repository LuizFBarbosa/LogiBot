package br.com.logibot.levelcheck.solver

import br.com.logibot.engine.Engine
import br.com.logibot.engine.level.Level
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.Block
import br.com.logibot.engine.program.Call
import br.com.logibot.engine.program.Condition
import br.com.logibot.engine.program.IfElse
import br.com.logibot.engine.program.RepeatUntil
import br.com.logibot.engine.program.slotCount
import br.com.logibot.engine.sim.Conditions
import br.com.logibot.engine.world.SphereColor
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.Repeat
import br.com.logibot.engine.sim.Stepper
import br.com.logibot.engine.world.StateKey
import br.com.logibot.engine.world.World

/**
 * Solver B (seção 6.2, passo 3): síntese de programas por enumeração sobre a gramática
 * (ações + REPETIR n {…}, aninhável), procurando o par (menos slots; desempate: menos ticks — regra A.7).
 *
 * Busca em profundidade com "branch and bound" (equivalente ao IDDFS da spec, mas numa única
 * passada): o limite inicial é a solução de referência, e só são explorados programas que podem
 * ser estritamente melhores. Podas exatas (não perdem o ótimo):
 * - prefixo que falha é descartado (a falha é definitiva);
 * - memo por estado nos limites de bloco de topo: estado já visto com <= slots e <= ticks;
 * - REPETIR cujo corpo não muda o mundo; REPETIR {REPETIR m {…}} com n·m <= 9; REPETIR só de giros
 *   (só REPETIR 2 { GIRAR_DIR } é útil);
 * - pares de giro equivalentes: GIRAR_DIR,GIRAR_ESQ ≡ GIRAR_ESQ,GIRAR_DIR e GIRAR_ESQ,GIRAR_ESQ ≡ GIRAR_DIR,GIRAR_DIR;
 *   em fases sem trilhos (o tempo não importa) sequências de 3+ giros também são podadas.
 * Funções e condicionais ainda não fazem parte da gramática (etapas 8–9): o resultado avisa.
 */
class ProgramSynthesizer(
    private val level: Level,
    private val allowLoops: Boolean,
    private val timeoutMs: Long,
    /** SE (ramos de 1 ação) e REPETIR_ATÉ (corpo de 1–2 ações): busca limitada. */
    private val allowConditionals: Boolean = false,
    /** Uma função F1 (corpo de até [maxFunctionSize] slots, sem chamadas) + chamadas na principal. */
    private val allowFunctions: Boolean = false,
    private val maxFunctionSize: Int = 4,
) {
    data class Solution(val program: Program, val slots: Int, val ticks: Int)

    /** [exhaustive] = a busca terminou sem estourar o tempo (o resultado é ótimo/provado). */
    data class Result(val best: Solution?, val exhaustive: Boolean, val nodes: Long, val millis: Long)

    private class St(val world: World, val ticks: Int)

    private class Item(val block: Block, val size: Int, val end: World, val dTicks: Int)

    private companion object {
        const val MAX_UNTIL = 60
    }

    private class TimeUp : RuntimeException("timeout", null, false, false)
    private class FoundFirst : RuntimeException("found", null, false, false)

    private val actions: List<ActionCommand> =
        level.allowedCommands.mapNotNull { it.action }.sortedBy { it.ordinal }
    private val tickLimit = minOf(level.energyBudget, Engine.MAX_PROGRAM_TICKS)
    private val timeless = !level.grid.hasRails

    private var maxSlots = 0
    private var stopAtFirst = false
    private var best: Solution? = null
    private var nodes = 0L
    private var deadline = 0L
    private var fnBody: List<Block>? = null
    private val memo = HashMap<StateKey, MutableList<Long>>()

    /** Sensores que fazem sentido nesta fase (os demais nunca mudam de valor aqui). */
    private val conditions: List<Condition> = buildList {
        add(Condition.ESFERA_A_FRENTE); add(Condition.CAMINHO_LIVRE); add(Condition.PILHA_VAZIA)
        if (level.initialWorld.pipes.isNotEmpty()) add(Condition.CANO_CHEIO)
        val colors = level.initialWorld.spheres.map { it.color }.toSet()
        if (SphereColor.BLUE in colors) add(Condition.COR_AZUL)
        if (SphereColor.RED in colors) add(Condition.COR_VERMELHO)
        if (SphereColor.GREEN in colors) add(Condition.COR_VERDE)
    }
    private val repeatCache = HashMap<StateKey, Pair<Int, List<Item>>>()
    private val goalCache = HashMap<StateKey, Boolean>()

    /**
     * @param maxSlots limite de slots (normalmente memorySlots).
     * @param initial solução já conhecida (a referência) usada como limite inicial.
     * @param stopAtFirst para na primeira solução (portão de conceito).
     */
    fun search(maxSlots: Int, initial: Solution? = null, stopAtFirst: Boolean = false): Result {
        this.maxSlots = maxSlots
        this.stopAtFirst = stopAtFirst
        best = initial
        nodes = 0
        memo.clear(); repeatCache.clear(); goalCache.clear()
        val t0 = System.currentTimeMillis()
        deadline = t0 + timeoutMs
        var exhaustive = true
        try {
            fnBody = null
            dfs(St(level.initialWorld, 0), 0, ArrayList(), null, null)
            if (allowFunctions) {
                for (body in functionCandidates(initial)) {
                    val size = body.slotCount()
                    if (!admissible(size + 1, 1)) continue
                    fnBody = body
                    memo.clear(); repeatCache.clear()
                    dfs(St(level.initialWorld, 0), size, ArrayList(), null, null)
                }
            }
        } catch (_: TimeUp) {
            exhaustive = false
        } catch (_: FoundFirst) {
            // primeira solução basta
        }
        fnBody = null
        return Result(best, exhaustive, nodes, System.currentTimeMillis() - t0)
    }

    // ---------- busca de topo ----------

    private fun admissible(slots: Int, ticks: Int): Boolean {
        if (slots > maxSlots || ticks > tickLimit) return false
        val b = best ?: return true
        if (stopAtFirst) return true
        return slots < b.slots || (slots == b.slots && ticks < b.ticks)
    }

    private fun dfs(st: St, used: Int, prefix: ArrayList<Block>, p1: Block?, p2: Block?) {
        if (prefix.isNotEmpty()) {
            if (!admissible(used, st.ticks)) return
            if (goalReached(st.world)) {
                best = Solution(Program(prefix.toList(), fnBody?.let { mapOf(1 to it) } ?: emptyMap()), used, st.ticks)
                if (stopAtFirst) throw FoundFirst()
                return
            }
        }
        if (!admissible(used + 1, st.ticks + 1)) return
        if (dominated(st.world.key(), used, st.ticks)) return

        val budget = (best?.takeIf { !stopAtFirst }?.slots ?: maxSlots).coerceAtMost(maxSlots) - used

        for (a in actions) {
            if (turnPruned(p1, p2, a)) continue
            val end = step(st, a) ?: continue
            prefix.add(Act(a)); dfs(end, used + 1, prefix, prefix.last(), p1); prefix.removeAt(prefix.lastIndex)
        }
        if (allowLoops && budget >= 2) {
            for (item in repeatItems(st.world, budget)) {
                if (item.size > budget) continue
                val ticks = st.ticks + item.dTicks
                if (ticks > tickLimit) continue
                prefix.add(item.block)
                dfs(St(item.end, ticks), used + item.size, prefix, item.block, p1)
                prefix.removeAt(prefix.lastIndex)
            }
        }
        for ((block, size, end) in extraItems(st, budget)) {
            prefix.add(block)
            dfs(end, used + size, prefix, block, p1)
            prefix.removeAt(prefix.lastIndex)
        }
    }

    /** Chamada de F1 e blocos condicionais (busca limitada; não cacheados por estado). */
    private fun extraItems(st: St, budget: Int): List<Triple<Block, Int, St>> {
        if (budget < 1) return emptyList()
        val out = ArrayList<Triple<Block, Int, St>>()
        fnBody?.let { body -> exec(st, body)?.let { out += Triple(Call(1), 1, it) } }
        if (allowConditionals && budget >= 2) {
            val singles = actions.map { listOf<Block>(Act(it)) }
            for (c in conditions) {
                for (then in singles) for (otherwise in listOf(emptyList<Block>()) + singles) {
                    if (then == otherwise) continue
                    val size = 1 + then.size + otherwise.size
                    if (size > budget) continue
                    val b = IfElse(c, then, otherwise)
                    exec(st, listOf(b))?.let { out += Triple(b, size, it) }
                }
                if (Conditions.evaluate(st.world, 0, c)) continue // REPETIR_ATÉ já satisfeito = nada
                val bodies = singles + actions.flatMap { a -> actions.map { b -> listOf<Block>(Act(a), Act(b)) } }
                for (body in bodies) {
                    val size = 1 + body.size
                    if (size > budget) continue
                    val b = RepeatUntil(c, body)
                    exec(st, listOf(b))?.let { out += Triple(b, size, it) }
                }
            }
        }
        return out
    }

    /** Corpos candidatos para F1: o da referência primeiro, depois sequências curtas (ações e REPETIR de 1 ação). */
    private fun functionCandidates(initial: Solution?): List<List<Block>> {
        val out = LinkedHashSet<List<Block>>()
        initial?.program?.functions?.get(1)?.let { if (it.none { b -> b is Call }) out += it }
        val atoms = actions.map { listOf<Block>(Act(it)) } +
            if (allowLoops) actions.flatMap { a -> (2..4).map { n -> listOf<Block>(Repeat(n, listOf(Act(a)))) } } else emptyList()
        fun rec(acc: List<Block>, size: Int) {
            if (acc.isNotEmpty()) out += acc
            if (size >= maxFunctionSize) return
            for (atom in atoms) {
                val s = atom.slotCount()
                if (size + s <= maxFunctionSize) rec(acc + atom, size + s)
            }
        }
        rec(emptyList(), 0)
        return out.filter { it.size >= 2 || it.singleOrNull() is Repeat }.sortedBy { it.slotCount() }
    }

    private fun dominated(key: StateKey, slots: Int, ticks: Int): Boolean {
        val list = memo.getOrPut(key) { ArrayList(2) }
        for (packed in list) {
            val s = (packed ushr 32).toInt(); val t = packed.toInt()
            if (s <= slots && t <= ticks) return true
        }
        list.removeAll { p -> (p ushr 32).toInt() >= slots && p.toInt() >= ticks }
        list.add((slots.toLong() shl 32) or ticks.toLong())
        return false
    }

    private fun goalReached(w: World): Boolean =
        goalCache.getOrPut(w.key()) { level.goal.isSatisfied(Stepper.settle(w)) }

    // ---------- geração de blocos ----------

    /**
     * Todos os REPETIR válidos a partir de [world] com até [budget] slots, deduplicados por estado
     * final (Pareto em slots/ticks). Cacheado por estado: depende só do estado e do orçamento.
     */
    private fun repeatItems(world: World, budget: Int): List<Item> {
        val key = world.key()
        repeatCache[key]?.let { (b, items) -> if (b >= budget) return items }
        val raw = ArrayList<Item>()
        val start = St(world, 0)
        forests(start, budget - 1) { body, bodySize, afterFirst -> repeatsOf(start, body, bodySize, afterFirst, raw) }

        // Pareto por estado final: menos slots, depois menos ticks.
        val byEnd = LinkedHashMap<StateKey, MutableList<Item>>()
        for (it in raw.sortedWith(compareBy<Item>({ it.size }, { it.dTicks }))) {
            val list = byEnd.getOrPut(it.end.key()) { ArrayList(1) }
            if (list.none { o -> o.size <= it.size && o.dTicks <= it.dTicks }) list += it
        }
        val items = byEnd.values.flatten().sortedWith(compareBy<Item>({ it.size }, { it.dTicks }))
        repeatCache[key] = budget to items
        return items
    }

    /** Gera REPETIR n {body} (n = 2..9) a partir do corpo já executado uma vez. */
    private fun repeatsOf(start: St, body: List<Block>, bodySize: Int, afterFirst: St, out: MutableList<Item>) {
        if (afterFirst.world == start.world) return // corpo não muda nada
        val allTurns = body.all { it is Act && it.command.isTurn }
        if (allTurns && !(body.size == 1 && (body[0] as Act).command == ActionCommand.GIRAR_DIR)) return
        val inner = body.singleOrNull() as? Repeat
        val frozen = body.toList()
        var cur = afterFirst
        for (n in 2..9) {
            cur = exec(cur, frozen) ?: return
            if (allTurns && n > 2) return
            if (inner != null && n * inner.times <= 9) continue
            out += Item(Repeat(n, frozen), 1 + bodySize, cur.world, cur.ticks - start.ticks)
        }
    }

    /**
     * Enumera corpos (sequências não vazias de itens) com até [maxSize] slots, simulando a 1ª volta
     * para descartar prefixos que falham. [f] recebe a lista mutável (copiar se for guardar).
     */
    private fun forests(start: St, maxSize: Int, f: (List<Block>, Int, St) -> Unit) {
        val acc = ArrayList<Block>()
        fun rec(cur: St, size: Int, p1: Block?, p2: Block?) {
            if (acc.isNotEmpty()) f(acc, size, cur)
            if (size >= maxSize) return
            for (a in actions) {
                if (turnPruned(p1, p2, a)) continue
                val end = step(cur, a) ?: continue
                val b = Act(a)
                acc.add(b); rec(end, size + 1, b, p1); acc.removeAt(acc.lastIndex)
            }
            for ((block, s2, end) in extraItems(cur, maxSize - size)) {
                acc.add(block); rec(end, size + s2, block, p1); acc.removeAt(acc.lastIndex)
            }
            if (allowLoops && maxSize - size >= 2) {
                val nested = ArrayList<Item>()
                forests(cur, maxSize - size - 1) { body, bodySize, afterFirst -> repeatsOf(cur, body, bodySize, afterFirst, nested) }
                for (it in nested) {
                    acc.add(it.block); rec(St(it.end, cur.ticks + it.dTicks), size + it.size, it.block, p1); acc.removeAt(acc.lastIndex)
                }
            }
        }
        rec(start, 0, null, null)
    }

    private fun exec(st: St, blocks: List<Block>): St? {
        var cur = st
        for (b in blocks) {
            cur = when (b) {
                is Act -> step(cur, b.command) ?: return null
                is Repeat -> {
                    var c = cur
                    repeat(b.times) { c = exec(c, b.body) ?: return null }
                    c
                }
                is Call -> exec(cur, fnBody ?: return null) ?: return null
                is IfElse -> exec(cur, if (Conditions.evaluate(cur.world, 0, b.condition)) b.then else b.otherwise) ?: return null
                is RepeatUntil -> {
                    var c = cur
                    var guard = 0
                    while (!Conditions.evaluate(c.world, 0, b.condition)) {
                        if (++guard > MAX_UNTIL) return null
                        c = exec(c, b.body) ?: return null
                    }
                    c
                }
            }
        }
        return cur
    }

    private fun step(st: St, a: ActionCommand): St? {
        if ((++nodes and 0xFFF) == 0L && System.currentTimeMillis() > deadline) throw TimeUp()
        if (st.ticks + 1 > tickLimit) return null
        val w = Stepper.tick(st.world, a) ?: return null
        return St(w, st.ticks + 1)
    }

    /** Poda de giros equivalentes (ver KDoc da classe). */
    private fun turnPruned(p1: Block?, p2: Block?, a: ActionCommand): Boolean {
        if (!a.isTurn) return false
        val c1 = (p1 as? Act)?.command
        if (c1 == ActionCommand.GIRAR_DIR && a == ActionCommand.GIRAR_ESQ) return true
        if (c1 == ActionCommand.GIRAR_ESQ && a == ActionCommand.GIRAR_ESQ) return true
        if (timeless && c1 != null && c1.isTurn) {
            // Sem trilhos, esperar não serve: só GIRAR_DIR,GIRAR_DIR (meia-volta) sobrevive como dupla.
            if (c1 == ActionCommand.GIRAR_ESQ) return true
            val c2 = (p2 as? Act)?.command
            if (c2 != null && c2.isTurn) return true
            if (a == ActionCommand.GIRAR_ESQ) return true
        }
        return false
    }
}
