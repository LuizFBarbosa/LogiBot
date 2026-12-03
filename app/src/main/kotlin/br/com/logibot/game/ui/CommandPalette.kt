package br.com.logibot.game.ui

import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.logibot.R
import br.com.logibot.editor.DragState
import br.com.logibot.editor.DropResult
import br.com.logibot.editor.NewBlock
import br.com.logibot.engine.metrics.BrainMetrics
import br.com.logibot.engine.metrics.MemoryZone
import br.com.logibot.ui.icons.LogiIcons

/**
 * Paleta: toque insere no cursor. Itens ficam bloqueados quando a memória está cheia
 * (zona BLOCKED do Cérebro de Luz). Durante um arraste vira a LIXEIRA.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommandPalette(
    items: List<NewBlock>,
    slotsUsed: Int,
    parSlots: Int,
    memorySlots: Int,
    canAdd: Boolean,
    drag: DragState,
    onInsert: (NewBlock) -> Unit,
    modifier: Modifier = Modifier,
) {
    // A memória (slots/par/cheia) aparece no Cérebro de Luz; aqui só há um rótulo para TalkBack.
    val memoryCd = stringResource(R.string.program_memory, slotsUsed, memorySlots) +
        if (!canAdd) ". " + stringResource(R.string.palette_full) else ""
    Column(modifier.semantics { contentDescription = memoryCd }.testTag("memory")) {
        if (drag.draggingId != null) {
            TrashZone(drag)
        } else {
            // Todos os comandos à vista (quebram linha), cada um com a cor do seu tipo.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (item in items) {
                    val (icon, label, tag) = paletteEntry(item)
                    Row(
                        Modifier
                            .heightIn(min = 48.dp)
                            .alpha(if (canAdd) 1f else 0.4f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(item.category().color)
                            .clickable(enabled = canAdd, role = Role.Button) { onInsert(item) }
                            .testTag("palette-$tag")
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun paletteEntry(item: NewBlock): Triple<ImageVector, String, String> = when (item) {
    is NewBlock.Action -> Triple(LogiIcons.forCommand(item.command), stringResource(item.command.labelRes()), item.command.name)
    NewBlock.RepeatN -> Triple(LogiIcons.Repeat, stringResource(R.string.palette_repeat), "REPETIR")
    is NewBlock.RepeatUntilCond -> Triple(LogiIcons.Repeat, stringResource(R.string.palette_repeat_until), "REPETIR_ATE")
    is NewBlock.IfCond -> Triple(LogiIcons.Branch, stringResource(R.string.palette_if), "SE")
    is NewBlock.CallFn -> Triple(LogiIcons.Function, "F${item.function}", "F${item.function}")
}

@Composable
private fun TrashZone(drag: DragState) {
    val cs = MaterialTheme.colorScheme
    val hovered = drag.hover is DropResult.Delete
    val cd = stringResource(R.string.editor_trash)
    DisposableEffect(Unit) { onDispose { drag.trashRect = null } }
    Box(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .onGloballyPositioned { drag.trashRect = it.boundsInRoot() }
            .clip(RoundedCornerShape(12.dp))
            .background(if (hovered) cs.errorContainer else cs.surfaceVariant)
            .border(2.dp, cs.error, RoundedCornerShape(12.dp))
            .semantics { contentDescription = cd }
            .testTag("trash"),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(LogiIcons.Trash, null, tint = cs.error, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Text(cd, color = cs.onSurface, style = MaterialTheme.typography.titleSmall)
        }
    }
}
