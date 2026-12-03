package br.com.logibot.game.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import br.com.logibot.ui.achievements.titleRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import br.com.logibot.R
import br.com.logibot.game.VictoryInfo
import br.com.logibot.ui.icons.LogiIcons
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Tela de vitória: estrelas, Luz (com o porquê), recorde, Brilho do capítulo e terminais novos. */
@Composable
fun VictoryDialog(
    info: VictoryInfo,
    onImprove: () -> Unit,
    achievements: List<br.com.logibot.data.progress.Achievement> = emptyList(),
    reduceMotion: Boolean = false,
    onNext: (String) -> Unit,
    onLevels: () -> Unit,
) {
    val lang = stringResource(R.string.lang_code)
    Dialog(onDismissRequest = onImprove) {
        Card(Modifier.fillMaxWidth().testTag("victory")) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.victory_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Stars(info.stars)
                Text(
                    stringResource(R.string.victory_luz, info.luz),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                when {
                    info.newBest && info.previousBestLuz != null -> {
                        Text(stringResource(R.string.victory_new_best), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.victory_previous_best, info.previousBestLuz), style = MaterialTheme.typography.bodySmall)
                    }
                    !info.newBest && info.previousBestLuz != null ->
                        Text(stringResource(R.string.victory_best_kept, info.previousBestLuz), style = MaterialTheme.typography.bodyMedium)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(R.string.victory_slots, info.slots, info.parSlots), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.victory_ticks, info.ticks, info.parTicks), style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    stringResource(
                        when {
                            info.slotScore < 1.0 -> R.string.victory_tip_slots
                            info.tickScore < 1.0 -> R.string.victory_tip_ticks
                            else -> R.string.victory_perfect
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Column(Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(
                            R.string.victory_chapter_brilho,
                            info.chapter,
                            (info.brilhoBefore * 100).roundToInt(),
                            (info.brilhoAfter * 100).roundToInt(),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    LinearProgressIndicator(
                        progress = { info.brilhoAfter.toFloat() },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
                if (info.evolvedNow) {
                    // Evolução do módulo (seção 9): a cabeça acende e pulsa (estática com "reduzir animações").
                    val glow = if (reduceMotion) 1f else {
                        val t = rememberInfiniteTransition(label = "evo")
                        t.animateFloat(0.4f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "glow").value
                    }
                    br.com.logibot.ui.brain.LightBrainHead(
                        eyes = 1f, module = glow, mood = br.com.logibot.game.BrainMood.MAX_LUZ, pulse = glow,
                        modifier = Modifier.size(72.dp),
                    )
                    Text(stringResource(R.string.victory_evolved), style = MaterialTheme.typography.titleSmall)
                }
                if (achievements.isNotEmpty()) {
                    Text(stringResource(R.string.victory_achievements), style = MaterialTheme.typography.labelLarge)
                    for (a in achievements) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(LogiIcons.Trophy, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text(" " + stringResource(a.titleRes()), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                for (t in info.newTerminals) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(stringResource(R.string.victory_terminal), style = MaterialTheme.typography.labelLarge)
                            Text(t.forLanguage(lang), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                val next = info.nextLevelId
                if (next != null) {
                    Button(onClick = { onNext(next) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("victory-next")) {
                        Text(stringResource(R.string.victory_next))
                    }
                }
                OutlinedButton(onClick = onImprove, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("victory-improve")) {
                    Text(stringResource(R.string.victory_improve))
                }
                TextButton(onClick = onLevels, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.victory_levels))
                }
            }
        }
    }
}

/** 3 estrelas: preenchidas = conquistadas; contorno = faltando (forma + preenchimento, não só cor). */
@Composable
fun Stars(count: Int, size: Int = 40) {
    val cd = stringResource(R.string.victory_stars_cd, count)
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.outline
    val path = remember { Path() }
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = cd }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0 until 3) {
            val filled = i < count
            Canvas(Modifier.size(size.dp)) {
                path.reset()
                val cx = this.size.width / 2; val cy = this.size.height / 2
                val ro = this.size.width / 2; val ri = ro * 0.45f
                for (k in 0 until 10) {
                    val r = if (k % 2 == 0) ro else ri
                    val a = -PI / 2 + k * PI / 5
                    val x = cx + (r * cos(a)).toFloat(); val y = cy + (r * sin(a)).toFloat()
                    if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                if (filled) drawPath(path, on) else drawPath(path, Color.Transparent)
                drawPath(path, if (filled) on else off, style = Stroke(this.size.width * 0.06f))
            }
        }
    }
}
