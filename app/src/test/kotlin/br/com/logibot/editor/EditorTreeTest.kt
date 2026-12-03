package br.com.logibot.editor

import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.GIRAR_DIR
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.ActionCommand.SOLTAR
import br.com.logibot.engine.program.Block
import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.program.Call
import br.com.logibot.engine.program.Condition
import br.com.logibot.engine.program.IfElse
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.Repeat
import br.com.logibot.testing.FileLevelRepository
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EditorTreeTest {

    private val nested = Program(
        listOf(
            Act(PEGAR),
            Repeat(3, listOf(Act(ANDAR), IfElse(Condition.ESFERA_A_FRENTE, listOf(Act(GIRAR_DIR)), listOf(Act(ANDAR), Act(SOLTAR))))),
            Call(1),
        ),
        mapOf(1 to listOf(Act(ANDAR))),
    )

    @Test
    fun `ida e volta Program - arvore preserva tudo (Ato 1 e programa aninhado)`() {
        val refs = runBlocking { FileLevelRepository().levels().map { it.level.referenceSolution } }
        for (p in refs + nested) assertEquals(p, EditorTree.fromProgram(p).toProgram())
    }

    @Test
    fun `pathOf e idAt sao inversos, inclusive no SENAO`() {
        val t = EditorTree.fromProgram(nested)
        val all = mutableListOf<Node>()
        fun collect(ns: List<Node>) { ns.forEach { all += it; it.branches.forEach(::collect) } }
        t.roots.values.forEach(::collect)
        for (n in all) assertEquals(n.id, t.idAt(t.pathOf(n.id)!!), "nó ${n.id}")
        // SOLTAR está no SENÃO: then tem 1 bloco, então o índice é 1 + 1 = 2 (convenção do engine)
        val soltar = all.single { it.action == SOLTAR }
        assertEquals(BlockPath(0, listOf(1, 1, 2)), t.pathOf(soltar.id))
        assertEquals(Act(SOLTAR), nested.blockAt(t.pathOf(soltar.id)!!))
    }

    @Test
    fun `inserir dentro de conteiner e no fim`() {
        var t = EditorTree()
        val (t1, rep) = t.create(NewBlock.RepeatN); t = t1.insert(InsertPoint(0, null, 0, 0), rep)!!
        val (t2, walk) = t.create(NewBlock.Action(ANDAR)); t = t2.insert(InsertPoint(0, rep.id, 0, 0), walk)!!
        val (t3, drop) = t.create(NewBlock.Action(SOLTAR)); t = t3.insert(InsertPoint(0, null, 0, 1), drop)!!
        assertEquals(Program.of(Repeat(2, listOf(Act(ANDAR))), Act(SOLTAR)), t.toProgram())
        assertEquals(3, t.toProgram().slots)
    }

    @Test
    fun `mover reordena e ajusta o indice na mesma lista`() {
        val t = EditorTree.fromProgram(Program.of(Act(PEGAR), Act(ANDAR), Act(SOLTAR)))
        val pegar = t.list(0)[0].id
        val moved = t.move(pegar, InsertPoint(0, null, 0, 3))!! // para o fim
        assertEquals(listOf<Block>(Act(ANDAR), Act(SOLTAR), Act(PEGAR)), moved.toProgram().main)
        val back = moved.move(pegar, InsertPoint(0, null, 0, 0))!!
        assertEquals(t.toProgram(), back.toProgram())
    }

    @Test
    fun `mover para dentro de um REPETIR e para fora`() {
        val t = EditorTree.fromProgram(Program.of(Act(ANDAR), Repeat(2, listOf(Act(GIRAR_DIR)))))
        val walk = t.list(0)[0].id
        val rep = t.list(0)[1].id
        val inside = t.move(walk, InsertPoint(0, rep, 0, 1))!!
        assertEquals(Program.of(Repeat(2, listOf(Act(GIRAR_DIR), Act(ANDAR)))), inside.toProgram())
        val out = inside.move(walk, InsertPoint(0, null, 0, 0))!!
        assertEquals(t.toProgram(), out.toProgram())
    }

    @Test
    fun `nao move um conteiner para dentro de si mesmo`() {
        val t = EditorTree.fromProgram(Program.of(Repeat(2, listOf(Repeat(3, listOf(Act(ANDAR)))))))
        val outer = t.list(0)[0].id
        val inner = t.list(0)[0].branches[0][0].id
        assertNull(t.move(outer, InsertPoint(0, outer, 0, 0)))
        assertNull(t.move(outer, InsertPoint(0, inner, 0, 0)))
    }

    @Test
    fun `remover e atualizar`() {
        val t = EditorTree.fromProgram(Program.of(Act(PEGAR), Repeat(4, listOf(Act(ANDAR)))))
        val rep = t.list(0)[1].id
        assertEquals(Program.of(Act(PEGAR), Repeat(9, listOf(Act(ANDAR)))), t.update(rep) { it.copy(times = 9) }!!.toProgram())
        assertEquals(Program.of(Act(PEGAR)), t.remove(rep)!!.toProgram())
        assertNull(t.remove(9999))
    }

    @Test
    fun `funcoes ficam em listas proprias`() {
        val t = EditorTree.fromProgram(nested)
        assertEquals(1, t.list(1).size)
        val (t1, n) = t.create(NewBlock.Action(GIRAR_DIR))
        val t2 = t1.insert(InsertPoint(2, null, 0, 0), n)!!
        assertEquals(listOf<Block>(Act(GIRAR_DIR)), t2.toProgram().functions[2])
        assertEquals(nested.slots + 1, t2.toProgram().slots)
    }
}
