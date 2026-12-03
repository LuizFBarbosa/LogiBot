package br.com.logibot.ui.brain

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.logibot.R
import br.com.logibot.engine.metrics.BrainMetrics
import br.com.logibot.engine.metrics.MemoryZone
import br.com.logibot.game.BrainMood
import br.com.logibot.ui.icons.LogiIcons
import kotlin.math.roundToInt

/**
 * Cérebro de Luz (seção 9): cabeça + três indicadores AO VIVO, cada um com valor numérico.
 * - Memória = slots/memorySlots em LEDs (✓ ótimo, ⚠ acima do par piscando devagar, ✗ cheia);
 * - Bateria = 1 − ticks/energyBudget;
 * - Brilho = termos do objetivo satisfeitos / total (acende os olhos).
 * O módulo do capítulo (lâmpada no Ato 1) brilha com o Brilho do capítulo.
 */
@Composable
fun LightBrainHud(
    slotsUsed: Int,
    parSlots: Int,
    memorySlots: Int,
    ticksUsed: Int,
    energyBudget: Int,
    satisfiedTerms: Int,
    totalTerms: Int,
    chapterBrilho: Double,
    mood: BrainMood,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val zone = BrainMetrics.memoryZone(slotsUsed, parSlots, memorySlots)
    val battery = BrainMetrics.battery(ticksUsed, energyBudget)
    val brilho = BrainMetrics.brilho(satisfiedTerms, totalTerms)

    val pulse = if (reduceMotion) 1f else {
        val t = rememberInfiniteTransition(label = "hud")
        t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "blink").value
    }

    Row(modifier.testTag("hud"), verticalAlignment = Alignment.CenterVertically) {
        val moodText = when (mood) {
            BrainMood.MAX_LUZ -> stringResource(R.string.brain_mood_max)
            BrainMood.ABOVE_PAR -> stringResource(R.string.brain_mood_above)
            BrainMood.NORMAL -> ""
        }
        val headCd = stringResource(R.string.brain_cd, (chapterBrilho * 100).roundToInt(), moodText)
        LightBrainHead(
            eyes = brilho.toFloat(),
            module = chapterBrilho.toFloat(),
            mood = mood,
            pulse = if (mood == BrainMood.MAX_LUZ) pulse else 1f,
            modifier = Modifier.size(64.dp).semantics { contentDescription = headCd },
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val zoneText = stringResource(
                when (zone) {
                    MemoryZone.OPTIMAL -> R.string.zone_optimal
                    MemoryZone.ABOVE_PAR -> R.string.zone_above_par
                    MemoryZone.BLOCKED -> R.string.zone_blocked
                },
            )
            Meter(
                label = stringResource(R.string.hud_memory),
                value = "$slotsUsed/$memorySlots",
                cd = stringResource(R.string.hud_memory_cd, slotsUsed, memorySlots, parSlots, zoneText),
                badge = {
                    val cs = MaterialTheme.colorScheme
                    when (zone) {
                        MemoryZone.OPTIMAL -> Icon(LogiIcons.Check, null, Modifier.size(14.dp), tint = cs.tertiary)
                        MemoryZone.ABOVE_PAR -> Icon(LogiIcons.Warning, null, Modifier.size(14.dp).alpha(pulse), tint = cs.error)
                        MemoryZone.BLOCKED -> Icon(LogiIcons.Breakpoint, null, Modifier.size(14.dp), tint = cs.error)
                    }
                },
            ) {
                Leds(used = slotsUsed, par = parSlots, total = memorySlots, Modifier.fillMaxWidth().height(10.dp))
            }
            Meter(
                label = stringResource(R.string.hud_battery),
                value = "${(battery * 100).roundToInt()}%",
                cd = stringResource(R.string.hud_battery_cd, (battery * 100).roundToInt()),
            ) { Bar(battery.toFloat(), MaterialTheme.colorScheme.secondary, segments = 10, Modifier.fillMaxWidth().height(10.dp)) }
            Meter(
                label = stringResource(R.string.hud_brilho),
                value = "$satisfiedTerms/$totalTerms",
                cd = stringResource(R.string.hud_brilho_cd, satisfiedTerms, totalTerms),
            ) { Bar(brilho.toFloat(), MaterialTheme.colorScheme.primary, segments = totalTerms.coerceIn(1, 10), Modifier.fillMaxWidth().height(10.dp)) }
        }
    }
}

@Composable
private fun Meter(
    label: String,
    value: String,
    cd: String,
    badge: (@Composable () -> Unit)? = null,
    bar: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = cd },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(64.dp))
        Column(Modifier.weight(1f)) { bar() }
        Spacer(Modifier.width(6.dp))
        badge?.invoke()
        Text(
            value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(44.dp).padding(start = 2.dp),
        )
    }
}

/** LEDs de memória: um por slot; os do par têm borda grossa (forma, não só cor). */
@Composable
private fun Leds(used: Int, par: Int, total: Int, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Canvas(modifier) {
        val n = total.coerceAtLeast(1)
        val gap = 2.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val x = i * (w + gap)
            val on = i < used
            val color = when {
                !on -> cs.surfaceVariant
                i < par -> cs.tertiary
                else -> cs.error
            }
            drawRoundRect(color, Offset(x, 0f), Size(w, size.height), CornerRadius(2.dp.toPx()))
            if (i < par) drawRoundRect(cs.outline, Offset(x, 0f), Size(w, size.height), CornerRadius(2.dp.toPx()), style = Stroke(1.dp.toPx()))
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color, segments: Int, modifier: Modifier) {
    val bg = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * (segments - 1)) / segments
        val lit = fraction * segments
        for (i in 0 until segments) {
            val x = i * (w + gap)
            drawRoundRect(bg, Offset(x, 0f), Size(w, size.height), CornerRadius(2.dp.toPx()))
            val f = (lit - i).coerceIn(0f, 1f)
            if (f > 0f) drawRoundRect(color, Offset(x, 0f), Size(w * f, size.height), CornerRadius(2.dp.toPx()))
        }
    }
}

/**
 * Cabeça do Android. [eyes] (0..1) = Brilho da execução; [module] (0..1) = Brilho do capítulo
 * na lâmpada. Luz máxima: olhos viram ✓. Acima do par: triângulo de aviso.
 */
@Composable
fun LightBrainHead(eyes: Float, module: Float, mood: BrainMood, pulse: Float, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val path = remember { Path() }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val stroke = w * 0.04f
        val bulb = Offset(w / 2, h * 0.17f)
        val m = module.coerceIn(0f, 1f)
        if (m > 0f) {
            drawCircle(
                Brush.radialGradient(listOf(cs.primary.copy(alpha = 0.6f * m * pulse), Color.Transparent), bulb, w * 0.3f),
                radius = w * 0.3f, center = bulb,
            )
        }
        drawLine(cs.onSurfaceVariant, Offset(w / 2, h * 0.26f), Offset(w / 2, h * 0.36f), stroke)
        drawCircle(cs.primary.copy(alpha = 0.25f + 0.75f * m), w * 0.09f, bulb)
        drawCircle(cs.onSurfaceVariant, w * 0.09f, bulb, style = Stroke(stroke))

        val top = Offset(w * 0.14f, h * 0.36f)
        val size2 = Size(w * 0.72f, h * 0.56f)
        drawRoundRect(cs.surfaceVariant, top, size2, CornerRadius(w * 0.12f))
        drawRoundRect(cs.onSurfaceVariant, top, size2, CornerRadius(w * 0.12f), style = Stroke(stroke))

        val e = eyes.coerceIn(0f, 1f)
        for (x in floatArrayOf(w * 0.36f, w * 0.64f)) {
            val c = Offset(x, h * 0.6f)
            drawCircle(cs.primary.copy(alpha = 0.25f + 0.75f * e), w * 0.08f, c)
            if (mood == BrainMood.MAX_LUZ) {
                path.reset()
                path.moveTo(x - w * 0.045f, h * 0.6f); path.lineTo(x - w * 0.01f, h * 0.635f); path.lineTo(x + w * 0.05f, h * 0.565f)
                drawPath(path, cs.onPrimary, style = Stroke(w * 0.03f))
            }
        }
        if (mood == BrainMood.ABOVE_PAR) {
            path.reset()
            val cx = w * 0.82f; val cy = h * 0.36f; val r = w * 0.13f
            path.moveTo(cx, cy - r); path.lineTo(cx + r, cy + r * 0.8f); path.lineTo(cx - r, cy + r * 0.8f); path.close()
            drawPath(path, cs.error)
            drawLine(cs.onError, Offset(cx, cy - r * 0.35f), Offset(cx, cy + r * 0.3f), w * 0.025f)
        }
    }
}
