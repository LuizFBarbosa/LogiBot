package br.com.logibot.game.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.logibot.R
import br.com.logibot.engine.metrics.BrainMetrics
import br.com.logibot.engine.program.Condition
import br.com.logibot.engine.sim.Conditions
import br.com.logibot.engine.world.World
import kotlin.math.roundToInt

/** Inspetor: estado do Android, sensores, receptores e contadores do snapshot atual. */
@Composable
fun Inspector(
    world: World,
    index: Int,
    lastIndex: Int,
    programTick: Int,
    slotsUsed: Int,
    memorySlots: Int,
    energyBudget: Int,
    modifier: Modifier = Modifier,
) {
    val r = world.robots.firstOrNull() ?: return
    val yes = stringResource(R.string.yes)
    val no = stringResource(R.string.no)
    fun yn(b: Boolean) = if (b) yes else no

    Card(modifier.testTag("inspector")) {
        Column(Modifier.padding(12.dp)) {
            Text(
                stringResource(R.string.inspector_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            InspectorRow(stringResource(R.string.insp_position), stringResource(R.string.insp_position_value, r.pos.y + 1, r.pos.x + 1))
            InspectorRow(stringResource(R.string.insp_direction), stringResource(r.dir.labelRes()))
            InspectorRow(
                stringResource(R.string.insp_carrying),
                r.carrying?.let { stringResource(R.string.insp_carrying_sphere, it) } ?: stringResource(R.string.insp_carrying_none),
            )
            InspectorRow(stringResource(R.string.insp_sensors), "")
            for (c in Condition.entries) {
                InspectorRow("  ${c.name}", yn(Conditions.evaluate(world, 0, c)))
            }
            InspectorRow(stringResource(R.string.insp_receivers), "")
            for (rc in world.receivers) {
                InspectorRow("  ${rc.id}", stringResource(if (rc.active) R.string.receiver_on else R.string.receiver_off))
            }
            InspectorRow(stringResource(R.string.insp_tick), stringResource(R.string.insp_tick_value, index, lastIndex, programTick))
            InspectorRow(stringResource(R.string.insp_slots), "$slotsUsed / $memorySlots")
            InspectorRow(
                stringResource(R.string.insp_battery),
                "${(BrainMetrics.battery(programTick, energyBudget) * 100).roundToInt()}% ($programTick/$energyBudget)",
            )
        }
    }
}

@Composable
private fun InspectorRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}
