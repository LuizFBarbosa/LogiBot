package br.com.logibot.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import br.com.logibot.R
import br.com.logibot.data.progress.ProgressRules
import br.com.logibot.engine.metrics.BrainMetrics
import br.com.logibot.engine.program.DiffToken
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.program.ProgramDiff
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.engine.sim.Simulator
import br.com.logibot.engine.sim.Trace
import br.com.logibot.game.GameEvent
import br.com.logibot.game.GameUiState
import br.com.logibot.game.board.BoardCanvas
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Painel "Comparar" (seção 8): Atual × Melhor (ou Referência), diff de blocos e tick comum. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompareDialog(state: GameUiState, onEvent: (GameEvent) -> Unit) {
    val level = state.level ?: return
    val lang = stringResource(R.string.lang_code)
    val useReference = state.best?.bestSolution == null
    val other: Program = state.best?.bestSolution ?: level.referenceSolution
    val otherLabel = stringResource(if (useReference) R.string.compare_reference else R.string.compare_best)
    val otherTrace by produceState<Trace?>(null, other, level) {
        value = withContext(Dispatchers.Default) { Simulator.run(level, other) }
    }
    val current = state.trace
    val (left, right) = remember(state.program, other, lang) { ProgramDiff.diff(state.program, other, lang) }
    var tick by remember { mutableIntStateOf(0) }
    val maxTick = maxOf(current?.snapshots?.lastIndex ?: 0, otherTrace?.snapshots?.lastIndex ?: 0)
    val none = stringResource(R.string.compare_none)

    Dialog(onDismissRequest = { onEvent(GameEvent.ShowCompare(false)) }) {
        Card(Modifier.fillMaxWidth().testTag("compare")) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.compare_title), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatsColumn(
                        title = stringResource(R.string.compare_current),
                        slots = state.slotsUsed.toString(),
                        ticks = current?.metrics?.ticksUsed?.toString() ?: none,
                        luz = current?.takeIf { it.outcome == Outcome.Solved }
                            ?.let { BrainMetrics.luz(level.parSlots, level.parTicks, it.metrics.slotsUsed, it.metrics.ticksUsed).toString() } ?: none,
                        modifier = Modifier.weight(1f),
                    )
                    StatsColumn(
                        title = otherLabel,
                        slots = other.slots.toString(),
                        ticks = otherTrace?.metrics?.ticksUsed?.toString() ?: none,
                        luz = if (useReference) BrainMetrics.luz(level.parSlots, level.parTicks, level.parSlots, level.parTicks).toString()
                        else ProgressRules.displayLuz(state.best).toString(),
                        modifier = Modifier.weight(1f),
                    )
                }

                // Diff de blocos: + só no atual, − só no outro (ícone + forma, não só cor)
                DiffRow(stringResource(R.string.compare_current), left, "+", DiffToken.Kind.ONLY_LEFT)
                DiffRow(otherLabel, right, "−", DiffToken.Kind.ONLY_RIGHT)

                // Scrubber duplo: um tick comum para os dois
                if (current == null) {
                    Text(stringResource(R.string.compare_run_first), style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniBoard(stringResource(R.string.compare_current), current, level.initialWorld, tick, Modifier.weight(1f))
                    MiniBoard(otherLabel, otherTrace, level.initialWorld, tick, Modifier.weight(1f))
                }
                val tickText = stringResource(R.string.compare_tick, tick)
                Slider(
                    value = tick.toFloat(),
                    onValueChange = { tick = it.roundToInt() },
                    valueRange = 0f..maxOf(1, maxTick).toFloat(),
                    modifier = Modifier.semantics { stateDescription = tickText },
                )
                Text(tickText, style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { onEvent(GameEvent.ShowCompare(false)) }) { Text(stringResource(R.string.close)) }
            }
        }
    }
}

@Composable
private fun StatsColumn(title: String, slots: String, ticks: String, luz: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) { }) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.compare_slots, slots), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.compare_ticks, ticks), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.compare_luz, luz), style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiffRow(title: String, tokens: List<DiffToken>, mark: String, highlight: DiffToken.Kind) {
    val cs = MaterialTheme.colorScheme
    val only = stringResource(R.string.compare_only_here)
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (t in tokens) {
                val diff = t.kind == highlight
                Text(
                    (if (diff) "$mark " else "") + t.text,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (diff) cs.tertiaryContainer else cs.surfaceVariant)
                        .border(if (diff) 2.dp else 0.dp, if (diff) cs.tertiary else cs.surfaceVariant, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .semantics { if (diff) contentDescription = "${t.text}, $only" },
                )
            }
        }
    }
}

@Composable
private fun MiniBoard(label: String, trace: Trace?, fallback: br.com.logibot.engine.world.World, tick: Int, modifier: Modifier) {
    val world = trace?.snapshots?.let { it[minOf(tick, it.lastIndex)].world } ?: fallback
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        BoardCanvas(
            from = world, to = world, progress = { 1f },
            description = "$label: ${boardDescription(world)}",
            modifier = Modifier.fillMaxWidth().aspectRatio(world.grid.width / (world.grid.height + 0.22f)),
        )
    }
}
