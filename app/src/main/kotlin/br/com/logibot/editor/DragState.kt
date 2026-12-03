package br.com.logibot.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/** Resultado de soltar um bloco arrastado. */
sealed interface DropResult {
    data class Move(val id: Long, val to: InsertPoint) : DropResult
    data class Delete(val id: Long) : DropResult
    /** Toque longo sem arrastar: alterna o ponto de parada. */
    data class Tap(val id: Long) : DropResult
    data object None : DropResult
}

/**
 * Estado do arrastar-e-soltar do editor. Os alvos (blocos, áreas de soltar e lixeira) registram
 * seus retângulos em coordenadas da raiz; o ponteiro também fica em coordenadas da raiz.
 */
@Stable
class DragState {
    var draggingId by mutableStateOf<Long?>(null)
        private set
    var label by mutableStateOf("")
        private set
    var pointer by mutableStateOf(Offset.Zero)
        private set
    var hover by mutableStateOf<DropResult>(DropResult.None)
        private set

    private var start = Offset.Zero
    private val blockRects = HashMap<Long, Rect>()
    private val slotRects = HashMap<InsertPoint, Rect>()
    var trashRect: Rect? = null

    fun registerBlock(id: Long, r: Rect) { blockRects[id] = r }
    fun unregisterBlock(id: Long) { blockRects.remove(id) }
    fun registerSlot(p: InsertPoint, r: Rect) { slotRects[p] = r }
    fun unregisterSlot(p: InsertPoint) { slotRects.remove(p) }

    fun start(id: Long, label: String, at: Offset) {
        draggingId = id
        this.label = label
        start = at
        pointer = at
        hover = DropResult.None
    }

    fun moveBy(delta: Offset, tree: EditorTree) {
        pointer += delta
        hover = resolve(tree)
    }

    fun cancel() {
        draggingId = null
        hover = DropResult.None
    }

    /** Finaliza o arraste e diz o que fazer. */
    fun end(tree: EditorTree, tapSlopPx: Float): DropResult {
        val id = draggingId ?: return DropResult.None
        val moved = (pointer - start).getDistance()
        val result = if (moved < tapSlopPx) DropResult.Tap(id) else resolve(tree)
        cancel()
        return result
    }

    /** Alvo sob o ponteiro: o menor retângulo que o contém. */
    fun resolve(tree: EditorTree): DropResult {
        val id = draggingId ?: return DropResult.None
        val p = pointer
        if (trashRect?.contains(p) == true) return DropResult.Delete(id)
        var best: DropResult = DropResult.None
        var bestArea = Float.MAX_VALUE
        for ((other, r) in blockRects) {
            if (!r.contains(p) || tree.isWithin(other, id)) continue
            val area = r.width * r.height
            if (area < bestArea) {
                val loc = tree.locate(other)?.first ?: continue
                bestArea = area
                best = DropResult.Move(id, if (p.y < r.center.y) loc else loc.copy(index = loc.index + 1))
            }
        }
        for ((point, r) in slotRects) {
            if (!r.contains(p)) continue
            if (point.parent != null && tree.isWithin(point.parent, id)) continue
            val area = r.width * r.height
            if (area < bestArea) {
                bestArea = area
                best = DropResult.Move(id, point)
            }
        }
        return best
    }
}
