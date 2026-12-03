package br.com.logibot.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import br.com.logibot.R
import br.com.logibot.game.MarkerKind
import br.com.logibot.game.TimelineMarker
import br.com.logibot.ui.icons.LogiIcons
import kotlin.math.roundToInt

/**
 * Linha do tempo (depurador visual): um tick por posição, marcadores de eventos com formas
 * próprias, botões ⏮ ◀ ▶ ⏭. É um Slider semântico ("tick X de Y") com ações de TalkBack
 * para ir ao evento anterior/próximo. Desabilitada enquanto não há Trace válido.
 */
@Composable
fun TimelineScrubber(
    enabled: Boolean,
    index: Int,
    lastIndex: Int,
    markers: List<TimelineMarker>,
    onSeek: (Int) -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onEnd: () -> Unit,
    onPreviousEvent: () -> Unit,
    onNextEvent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stateText = stringResource(R.string.timeline_state, index, lastIndex)
    val nextLabel = stringResource(R.string.timeline_next_event)
    val prevLabel = stringResource(R.string.timeline_prev_event)
    val label = stringResource(R.string.timeline_label)
    val colors = MaterialTheme.colorScheme

    Column(modifier) {
        if (enabled && markers.isNotEmpty() && lastIndex > 0) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(36.dp)) {
                val inset = 12.dp
                val usable = maxWidth - inset * 2
                for (m in markers) {
                    val x = inset + usable * (m.index.toFloat() / lastIndex) - 14.dp
                    val desc = markerDescription(m)
                    Box(
                        Modifier
                            .offset(x = x)
                            .size(28.dp)
                            .clickable(role = Role.Button, onClickLabel = desc) { onSeek(m.index) }
                            .semantics { contentDescription = desc },
                        contentAlignment = Alignment.Center,
                    ) {
                        MarkerShape(m.kind, Modifier.size(18.dp), colors.primary, colors.secondary, colors.error, colors.tertiary, colors.onSurface)
                    }
                }
            }
        }
        Slider(
            value = index.toFloat(),
            onValueChange = { onSeek(it.roundToInt()) },
            valueRange = 0f..maxOf(1, lastIndex).toFloat(),
            enabled = enabled && lastIndex > 0,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("timeline")
                .semantics {
                    contentDescription = label
                    stateDescription = stateText
                    customActions = listOf(
                        CustomAccessibilityAction(prevLabel) { onPreviousEvent(); true },
                        CustomAccessibilityAction(nextLabel) { onNextEvent(); true },
                    )
                },
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onStart, enabled = enabled) { Icon(LogiIcons.SkipStart, stringResource(R.string.ctrl_to_start)) }
            IconButton(onClick = onBack, enabled = enabled) { Icon(LogiIcons.StepBack, stringResource(R.string.ctrl_step_back)) }
            Text(
                text = if (enabled) stateText else stringResource(R.string.timeline_disabled),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(onClick = onForward) { Icon(LogiIcons.StepForward, stringResource(R.string.ctrl_step)) }
            IconButton(onClick = onEnd, enabled = enabled) { Icon(LogiIcons.SkipEnd, stringResource(R.string.ctrl_to_end)) }
        }
    }
}

@Composable
private fun markerDescription(m: TimelineMarker): String = stringResource(
    when (m.kind) {
        MarkerKind.SPHERE_PICKED -> R.string.marker_picked
        MarkerKind.RECEIVER_ACTIVATED -> R.string.marker_receiver
        MarkerKind.VALVE_TOGGLED -> R.string.marker_valve
        MarkerKind.FAILURE -> R.string.marker_failure
        MarkerKind.GOAL -> R.string.marker_goal
        MarkerKind.SURPRISE -> R.string.marker_surprise
    },
    m.index,
)

/** Forma de cada marcador: triângulo (pegar), losango (receptor), quadrado (válvula), X (falha), círculo com ✓ (objetivo), "?" (surpresa). */
@Composable
fun MarkerShape(
    kind: MarkerKind,
    modifier: Modifier,
    primary: Color,
    secondary: Color,
    error: Color,
    tertiary: Color,
    neutral: Color,
) {
    val path = remember { Path() }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        when (kind) {
            MarkerKind.SPHERE_PICKED -> { path.reset(); path.moveTo(w / 2, 0f); path.lineTo(w, h); path.lineTo(0f, h); path.close(); drawPath(path, secondary) }
            MarkerKind.RECEIVER_ACTIVATED -> { path.reset(); path.moveTo(w / 2, 0f); path.lineTo(w, h / 2); path.lineTo(w / 2, h); path.lineTo(0f, h / 2); path.close(); drawPath(path, primary) }
            MarkerKind.VALVE_TOGGLED -> drawRect(secondary, Offset(w * 0.1f, h * 0.1f), Size(w * 0.8f, h * 0.8f))
            MarkerKind.FAILURE -> drawCross(error, w, h)
            MarkerKind.GOAL -> {
                drawCircle(tertiary)
                path.reset(); path.moveTo(w * 0.25f, h * 0.5f); path.lineTo(w * 0.45f, h * 0.7f); path.lineTo(w * 0.78f, h * 0.3f)
                drawPath(path, Color.White, style = Stroke(w * 0.14f))
            }
            MarkerKind.SURPRISE -> drawCircle(neutral, style = Stroke(w * 0.14f))
        }
    }
}

private fun DrawScope.drawCross(c: Color, w: Float, h: Float) {
    drawRect(c, style = Stroke(w * 0.12f))
    drawLine(c, Offset(w * 0.2f, h * 0.2f), Offset(w * 0.8f, h * 0.8f), strokeWidth = w * 0.14f)
    drawLine(c, Offset(w * 0.8f, h * 0.2f), Offset(w * 0.2f, h * 0.8f), strokeWidth = w * 0.14f)
}
