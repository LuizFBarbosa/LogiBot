package br.com.logibot.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand.ANDAR
import br.com.logibot.engine.program.ActionCommand.PEGAR
import br.com.logibot.engine.program.ActionCommand.SOLTAR
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.Repeat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DragStateTest {

    // Linha: [PEGAR 0..100] [REPETIR 110..210 (cabeçalho)] [SOLTAR 220..320]; corpo do REPETIR: [ANDAR 120..200 em y 60..100] [+ 205..245]
    private val tree = EditorTree.fromProgram(Program.of(Act(PEGAR), Repeat(2, listOf(Act(ANDAR))), Act(SOLTAR)))
    private val pegar = tree.list(0)[0].id
    private val rep = tree.list(0)[1].id
    private val andar = tree.list(0)[1].branches[0][0].id
    private val soltar = tree.list(0)[2].id

    private fun state() = DragState().apply {
        registerBlock(pegar, Rect(0f, 0f, 100f, 50f))
        registerBlock(rep, Rect(110f, 0f, 210f, 50f))
        registerBlock(soltar, Rect(220f, 0f, 320f, 50f))
        registerBlock(andar, Rect(120f, 60f, 200f, 100f))
        registerSlot(InsertPoint(0, rep, 0, 1), Rect(205f, 60f, 245f, 100f))
        trashRect = Rect(0f, 500f, 400f, 580f)
    }

    @Test
    fun `antes ou depois conforme a metade do bloco (lista vertical)`() {
        val d = state()
        d.start(soltar, "SOLTAR", Offset(270f, 25f))
        d.moveBy(Offset(-250f, -15f), tree) // y=10: metade de cima de PEGAR
        assertEquals(DropResult.Move(soltar, InsertPoint(0, null, 0, 0)), d.hover)
        d.moveBy(Offset(0f, 30f), tree) // y=40: metade de baixo
        assertEquals(DropResult.Move(soltar, InsertPoint(0, null, 0, 1)), d.hover)
    }

    @Test
    fun `area de soltar no fim do corpo do REPETIR`() {
        val d = state()
        d.start(pegar, "PEGAR", Offset(50f, 25f))
        d.moveBy(Offset(170f, 55f), tree) // (220, 80)
        assertEquals(DropResult.Move(pegar, InsertPoint(0, rep, 0, 1)), d.end(tree, 12f))
    }

    @Test
    fun `conteiner nao entra em si mesmo`() {
        val d = state()
        d.start(rep, "REPETIR", Offset(160f, 25f))
        d.moveBy(Offset(60f, 55f), tree) // em cima da área "+" do próprio corpo
        assertEquals(DropResult.None, d.hover)
    }

    @Test
    fun `lixeira e toque longo sem arrastar`() {
        val d = state()
        d.start(andar, "ANDAR", Offset(160f, 80f))
        d.moveBy(Offset(0f, 460f), tree)
        assertEquals(DropResult.Delete(andar), d.end(tree, 12f))

        d.start(andar, "ANDAR", Offset(160f, 80f))
        d.moveBy(Offset(3f, 2f), tree)
        assertEquals(DropResult.Tap(andar), d.end(tree, 12f))
        assertEquals(null, d.draggingId)
    }
}
