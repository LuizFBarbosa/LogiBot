package br.com.logibot.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import br.com.logibot.R
import br.com.logibot.editor.DragState
import br.com.logibot.editor.DropResult
import br.com.logibot.editor.EditorTree
import br.com.logibot.editor.InsertPoint
import br.com.logibot.editor.Node
import br.com.logibot.editor.NodeKind
import br.com.logibot.game.GameEvent
import br.com.logibot.ui.icons.LogiIcons

/** Tudo o que o editor precisa para desenhar e emitir eventos. */
class EditorModel(
    val tree: EditorTree,
    val tab: Int,
    val tabs: List<Int>,
    val caret: InsertPoint,
    val selected: Long?,
    val activeId: Long?,
    val pausedId: Long?,
    val breakpointIds: Set<Long>,
)

/**
 * Editor de blocos 2.0 — lista vertical, um comando por linha:
 * - cada bloco tem a cor do seu tipo e um **X sempre visível** para remover (com "Desfazer");
 * - REPETIR / REPETIR ATÉ / SE abraçam os blocos de dentro em forma de "C";
 * - o número de repetições muda no próprio bloco (− 4× +) e a condição troca com um toque;
 * - toque num bloco: o próximo comando entra logo depois dele (linha de inserção);
 * - "+ Adicionar aqui" no fim de cada lista põe a inserção ali;
 * - toque longo parado: ponto de parada; toque longo + arrastar: mover (ou soltar na lixeira);
 * - TalkBack: ações personalizadas em cada bloco (mover, remover, ponto de parada, repetições).
 */
@Composable
fun ProgramEditor(
    model: EditorModel,
    drag: DragState,
    onEvent: (GameEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (model.tabs.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (fn in model.tabs) {
                    FilterChip(
                        selected = fn == model.tab,
                        onClick = { onEvent(GameEvent.SelectTab(fn)) },
                        label = { Text(if (fn == 0) stringResource(R.string.editor_tab_main) else "F$fn") },
                        modifier = Modifier.height(48.dp).testTag("tab-$fn"),
                    )
                }
            }
        }
        val list = model.tree.list(model.tab)
        if (list.isEmpty() && model.tab == 0) {
            Text(
                stringResource(R.string.program_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        NodeList(list, InsertPoint(model.tab, null, 0, 0), model, drag, onEvent, Counter(), accent = null)
    }
}

private class Counter { var n = 0 }

@Composable
private fun NodeList(
    nodes: List<Node>,
    listPoint: InsertPoint,
    model: EditorModel,
    drag: DragState,
    onEvent: (GameEvent) -> Unit,
    counter: Counter,
    accent: Color?,
) {
    val caretHere = model.caret.function == listPoint.function && model.caret.parent == listPoint.parent &&
        model.caret.branch == listPoint.branch
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        nodes.forEachIndexed { i, n ->
            if (caretHere && model.caret.index == i) CaretLine()
            counter.n++
            NodeView(n, counter.n, model, drag, onEvent, counter)
        }
        val end = listPoint.copy(index = nodes.size)
        val caretAtEnd = caretHere && model.caret.index >= nodes.size
        if (caretAtEnd && nodes.isNotEmpty()) CaretLine()
        AddSlot(end, isCaret = caretAtEnd, drag = drag, accent = accent, onClick = { onEvent(GameEvent.SetCaret(end)) })
    }
}

@Composable
private fun NodeView(
    n: Node,
    number: Int,
    model: EditorModel,
    drag: DragState,
    onEvent: (GameEvent) -> Unit,
    counter: Counter,
) {
    if (!n.isContainer) {
        BlockRow(n, number, model, drag, onEvent, shape = RoundedCornerShape(12.dp))
        return
    }
    // Forma de "C": cabeçalho, braço lateral com os blocos de dentro e base.
    val color = n.category().color
    Column(Modifier.fillMaxWidth()) {
        BlockRow(n, number, model, drag, onEvent, shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomEnd = 12.dp))
        n.branches.forEachIndexed { b, body ->
            if (n.kind == NodeKind.IF && b == 1) {
                // braço do meio "SENÃO"
                Box(
                    Modifier.padding(end = 48.dp).fillMaxWidth().height(28.dp)
                        .background(color, RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp)),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        stringResource(R.string.editor_else),
                        color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Box(Modifier.width(ARM).fillMaxHeight().background(color))
                Column(Modifier.weight(1f).padding(start = 6.dp, top = 4.dp, bottom = 4.dp)) {
                    NodeList(body, InsertPoint(model.tab, n.id, b, 0), model, drag, onEvent, counter, accent = color)
                }
            }
        }
        Box(
            Modifier.width(96.dp).height(14.dp)
                .background(color, RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp, topEnd = 12.dp)),
        )
    }
}

private val ARM: Dp = 16.dp

@Composable
fun nodeLabel(n: Node): String = when (n.kind) {
    NodeKind.ACTION -> stringResource(n.action!!.labelRes())
    NodeKind.REPEAT -> stringResource(R.string.block_repeat)
    NodeKind.REPEAT_UNTIL -> stringResource(R.string.block_repeat_until)
    NodeKind.IF -> stringResource(R.string.block_if)
    NodeKind.CALL -> stringResource(R.string.block_function, n.function)
}

@Composable
private fun nodeSpoken(n: Node): String = when (n.kind) {
    NodeKind.ACTION -> stringResource(n.action!!.labelRes())
    NodeKind.REPEAT -> stringResource(R.string.cmd_repetir, n.times)
    NodeKind.REPEAT_UNTIL -> stringResource(R.string.cmd_repetir_ate, stringResource(n.condition!!.labelRes()))
    NodeKind.IF -> stringResource(R.string.cmd_se, stringResource(n.condition!!.labelRes()))
    NodeKind.CALL -> stringResource(R.string.cmd_call, n.function)
}

private fun nodeIcon(n: Node) = when (n.kind) {
    NodeKind.ACTION -> LogiIcons.forCommand(n.action!!)
    NodeKind.CALL -> LogiIcons.Function
    NodeKind.IF -> LogiIcons.Branch
    else -> LogiIcons.Repeat
}

/** Uma linha de bloco: [ícone + nome (arrasta/seleciona)] [controles] [X]. */
@Composable
private fun BlockRow(
    n: Node,
    number: Int,
    model: EditorModel,
    drag: DragState,
    onEvent: (GameEvent) -> Unit,
    shape: RoundedCornerShape,
) {
    val isActive = n.id == model.activeId
    val isSelected = n.id == model.selected
    val hasBp = n.id in model.breakpointIds
    val isPaused = n.id == model.pausedId
    val dragging = drag.draggingId == n.id
    val color = n.category().color
    val label = nodeLabel(n)
    val spoken = nodeSpoken(n)
    val cd = stringResource(R.string.block_cd, spoken, number)
    val state = listOfNotNull(
        stringResource(R.string.block_running).takeIf { isActive },
        stringResource(R.string.block_breakpoint).takeIf { hasBp },
    ).joinToString(", ")
    val actions = blockActions(n, onEvent)
    val toggleLabel = stringResource(R.string.block_toggle_breakpoint)
    val haptics = LocalHapticFeedback.current
    val slop = with(LocalDensity.current) { 12.dp.toPx() }
    val currentTree by rememberUpdatedState(model.tree)
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val highlight = MaterialTheme.colorScheme.onSurface

    DisposableEffect(n.id) { onDispose { drag.unregisterBlock(n.id) } }

    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .onGloballyPositioned { c -> coords[0] = c; drag.registerBlock(n.id, c.boundsInRoot()) }
            .alpha(if (dragging) 0.35f else 1f)
            .clip(shape)
            .background(color)
            .then(
                when {
                    isActive || isPaused -> Modifier.border(4.dp, Color(0xFFFFE066), shape)
                    isSelected -> Modifier.border(3.dp, highlight, shape)
                    else -> Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .pointerInput(n.id) {
                    // Um único detector: toque = selecionar; toque longo parado = breakpoint;
                    // toque longo + arrastar = mover (ou lixeira).
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var up: PointerInputChange? = null
                        val beforeLongPress = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            up = waitForUpOrCancellation()
                        }
                        if (beforeLongPress != null) {
                            up?.let { it.consume(); onEvent(GameEvent.SelectBlock(n.id)) }
                            return@awaitEachGesture
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        drag.start(n.id, label, coords[0]?.localToRoot(down.position) ?: down.position)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) { change.consume(); break }
                            val delta = change.positionChange()
                            if (delta != Offset.Zero) {
                                change.consume()
                                drag.moveBy(delta, currentTree)
                            }
                        }
                        when (val r = drag.end(currentTree, slop)) {
                            is DropResult.Tap -> onEvent(GameEvent.ToggleBreakpointId(r.id))
                            is DropResult.Move -> onEvent(GameEvent.MoveBlock(r.id, r.to))
                            is DropResult.Delete -> onEvent(GameEvent.DeleteBlock(r.id))
                            DropResult.None -> Unit
                        }
                    }
                }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = cd
                    stateDescription = state
                    selected = isSelected
                    customActions = actions
                    onClick { onEvent(GameEvent.SelectBlock(n.id)); true }
                    onLongClick(label = toggleLabel) { onEvent(GameEvent.ToggleBreakpointId(n.id)); true }
                }
                .testTag("block-$number")
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isActive) {
                Icon(LogiIcons.Play, null, Modifier.size(16.dp), tint = Color(0xFFFFE066))
                Spacer(Modifier.width(4.dp))
            }
            Icon(nodeIcon(n), null, Modifier.size(22.dp), tint = Color.White)
            Spacer(Modifier.width(8.dp))
            Text(label, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            if (hasBp) {
                Spacer(Modifier.width(6.dp))
                Icon(LogiIcons.Breakpoint, null, tint = Color(0xFFFF8A80), modifier = Modifier.size(14.dp))
            }
        }
        // Controles no próprio bloco
        if (n.kind == NodeKind.REPEAT) TimesStepper(n, onEvent)
        if (n.condition != null) ConditionChip(n, onEvent)
        // X sempre visível
        val removeCd = stringResource(R.string.block_remove, spoken)
        Box(
            Modifier
                .size(48.dp)
                .clickable(role = Role.Button, onClickLabel = removeCd) { onEvent(GameEvent.DeleteBlock(n.id)) }
                .semantics { contentDescription = removeCd }
                .testTag("delete-$number"),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(LogiIcons.Close, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** − 4× + dentro do bloco REPETIR. */
@Composable
private fun TimesStepper(n: Node, onEvent: (GameEvent) -> Unit) {
    val minus = stringResource(R.string.act_times_minus)
    val plus = stringResource(R.string.act_times_plus)
    val timesCd = stringResource(R.string.block_times_cd, n.times)
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.18f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton("−", minus, enabled = n.times > Node.MIN_TIMES, tag = "times-minus-${n.id}") { onEvent(GameEvent.ChangeTimes(n.id, -1)) }
        Text(
            stringResource(R.string.block_times, n.times),
            color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { contentDescription = timesCd },
        )
        StepButton("+", plus, enabled = n.times < Node.MAX_TIMES, tag = "times-plus-${n.id}") { onEvent(GameEvent.ChangeTimes(n.id, +1)) }
    }
}

@Composable
private fun StepButton(text: String, cd: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp, 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = cd }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White.copy(alpha = if (enabled) 1f else 0.35f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

/** Condição em palavras ("esfera à frente"); um toque troca para a próxima. */
@Composable
private fun ConditionChip(n: Node, onEvent: (GameEvent) -> Unit) {
    val text = stringResource(n.condition!!.labelRes())
    val cd = stringResource(R.string.block_condition_cd, text)
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button) { onEvent(GameEvent.CycleCondition(n.id)) }
            .semantics { contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun blockActions(n: Node, onEvent: (GameEvent) -> Unit): List<CustomAccessibilityAction> {
    val back = stringResource(R.string.act_move_back)
    val fwd = stringResource(R.string.act_move_forward)
    val del = stringResource(R.string.act_delete)
    val bp = stringResource(R.string.block_toggle_breakpoint)
    val plus = stringResource(R.string.act_times_plus)
    val minus = stringResource(R.string.act_times_minus)
    val cond = stringResource(R.string.act_condition)
    return buildList {
        add(CustomAccessibilityAction(back) { onEvent(GameEvent.Shift(n.id, -1)); true })
        add(CustomAccessibilityAction(fwd) { onEvent(GameEvent.Shift(n.id, +1)); true })
        add(CustomAccessibilityAction(del) { onEvent(GameEvent.DeleteBlock(n.id)); true })
        add(CustomAccessibilityAction(bp) { onEvent(GameEvent.ToggleBreakpointId(n.id)); true })
        if (n.kind == NodeKind.REPEAT) {
            add(CustomAccessibilityAction(plus) { onEvent(GameEvent.ChangeTimes(n.id, +1)); true })
            add(CustomAccessibilityAction(minus) { onEvent(GameEvent.ChangeTimes(n.id, -1)); true })
        }
        if (n.condition != null) add(CustomAccessibilityAction(cond) { onEvent(GameEvent.CycleCondition(n.id)); true })
    }
}

/** Linha de inserção: o próximo comando da paleta entra aqui. */
@Composable
private fun CaretLine() {
    val cd = stringResource(R.string.editor_caret)
    Box(
        Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.primary)
            .semantics { contentDescription = cd }
            .testTag("caret"),
    )
}

/** "+ Adicionar aqui" no fim de uma lista: alvo de toque (inserção) e de soltar (arrastar). */
@Composable
private fun AddSlot(point: InsertPoint, isCaret: Boolean, drag: DragState, accent: Color?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val hovered = (drag.hover as? DropResult.Move)?.to == point
    val cd = stringResource(if (point.parent == null) R.string.editor_slot_program_end else R.string.editor_slot_end)
    val text = stringResource(if (point.parent == null) R.string.editor_add_end else R.string.editor_add_inside)
    DisposableEffect(point) { onDispose { drag.unregisterSlot(point) } }
    val lineColor = when {
        hovered || isCaret -> cs.primary
        accent != null -> accent
        else -> cs.outline
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .onGloballyPositioned { drag.registerSlot(point, it.boundsInRoot()) }
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCaret || hovered) cs.primaryContainer else Color.Transparent)
            .drawBehind {
                drawRoundRect(
                    color = lineColor,
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = cd; selected = isCaret }
            .testTag(if (point.parent == null) "slot-end" else "slot-${point.parent}-${point.branch}"),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text, color = lineColor, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 14.dp),
        )
    }
}
