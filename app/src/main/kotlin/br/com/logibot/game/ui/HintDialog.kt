package br.com.logibot.game.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.com.logibot.R
import br.com.logibot.data.progress.HintRules
import br.com.logibot.game.GameEvent
import br.com.logibot.game.GameUiState
import br.com.logibot.ui.icons.LogiIcons

/**
 * Dicas progressivas (seção 10): 3 níveis; a 1 é livre, a 2 libera após 1 falha ou 45 s,
 * a 3 após 2 falhas e custa 1 fusível. Depois de uma falha, mostra o diagnóstico gratuito.
 */
@Composable
fun HintDialog(state: GameUiState, onEvent: (GameEvent) -> Unit) {
    val level = state.level ?: return
    val lang = stringResource(R.string.lang_code)
    val hints = level.hints.forLanguage(lang)
    AlertDialog(
        onDismissRequest = { onEvent(GameEvent.ShowHint(false)) },
        confirmButton = { TextButton(onClick = { onEvent(GameEvent.ShowHint(false)) }) { Text(stringResource(R.string.hint_close)) } },
        icon = { Icon(LogiIcons.Hint, null) },
        title = { Text(stringResource(R.string.hint_title)) },
        modifier = Modifier.testTag("hint-dialog"),
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.diagnosis?.let { d ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Column(Modifier.padding(10.dp)) {
                            Text(stringResource(R.string.diagnosis_title), style = MaterialTheme.typography.labelLarge)
                            val msg = d.reason?.let { stringResource(it.messageRes()) } ?: stringResource(R.string.fail_timeout)
                            Text(stringResource(R.string.diagnosis, d.tick, msg), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { onEvent(GameEvent.JumpToDiagnosis); onEvent(GameEvent.ShowHint(false)) }) {
                                Text(stringResource(R.string.diagnosis_jump))
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (n in 1..3) {
                        val av = state.hintAvailability(n)
                        FilterChip(
                            selected = state.hintLevel == n,
                            onClick = { onEvent(GameEvent.ViewHint(n)) },
                            label = { Text(stringResource(R.string.hint_level, n)) },
                            leadingIcon = if (av == HintRules.Availability.FREE) null else {
                                { Icon(LogiIcons.Breakpoint, null, Modifier.size(14.dp)) }
                            },
                            enabled = av != HintRules.Availability.LOCKED,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("hint-$n"),
                        )
                    }
                }
                HorizontalDivider()
                val n = state.hintLevel
                when (state.hintAvailability(n)) {
                    HintRules.Availability.FREE -> Text(hints.getOrElse(n - 1) { "" }, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("hint-text"))
                    HintRules.Availability.LOCKED -> Text(
                        stringResource(if (n == 2) R.string.hint_locked_2 else R.string.hint_locked_3),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    HintRules.Availability.NEEDS_FUSE -> Column(horizontalAlignment = Alignment.Start) {
                        Button(onClick = { onEvent(GameEvent.BuyHint) }, enabled = state.fuses > 0, modifier = Modifier.testTag("hint-buy")) {
                            Text(stringResource(R.string.hint_buy, state.fuses))
                        }
                        if (state.noFuseWarning || state.fuses == 0) {
                            Text(stringResource(R.string.hint_no_fuse), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text(stringResource(R.string.hint_fuses, state.fuses), style = MaterialTheme.typography.labelMedium)
            }
        },
    )
}

/** Modo Prever: pergunta, acompanhamento e resultado (com ponto de surpresa). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PredictionPanel(state: GameUiState, onEvent: (GameEvent) -> Unit, modifier: Modifier = Modifier) {
    val p = state.prediction ?: return
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = modifier.testTag("prediction"),
        colors = CardDefaults.cardColors(
            containerColor = when {
                p.phase != br.com.logibot.game.PredictionUi.Phase.RESULT -> cs.secondaryContainer
                p.result?.correct == true -> cs.tertiaryContainer
                else -> cs.errorContainer
            },
        ),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (p.phase) {
                br.com.logibot.game.PredictionUi.Phase.ASKING -> {
                    Text(stringResource(R.string.predict_title), style = MaterialTheme.typography.titleMedium)
                    if (p.mode == br.com.logibot.engine.level.PredictMode.SPHERE_FINAL_TILE) {
                        Text(stringResource(R.string.predict_sphere), style = MaterialTheme.typography.bodyMedium)
                        // Alternativa acessível ao toque no tabuleiro: lista "linha, coluna".
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (t in p.candidateTiles.sortedWith(compareBy({ it.y }, { it.x }))) {
                                FilterChip(
                                    selected = p.selectedTile == t,
                                    onClick = { onEvent(GameEvent.PredictTile(t)) },
                                    label = { Text(stringResource(R.string.predict_tile, t.y + 1, t.x + 1)) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                    } else {
                        Text(stringResource(R.string.predict_terms), style = MaterialTheme.typography.bodyMedium)
                        for (id in p.terms) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.Checkbox(
                                    checked = id in p.selectedTerms,
                                    onCheckedChange = { onEvent(GameEvent.PredictTerm(id)) },
                                    modifier = Modifier.testTag("predict-$id"),
                                )
                                Text(id, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onEvent(GameEvent.ConfirmPrediction) }, enabled = p.canConfirm, modifier = Modifier.testTag("predict-confirm")) {
                            Text(stringResource(R.string.predict_confirm))
                        }
                        OutlinedButton(onClick = { onEvent(GameEvent.SkipPrediction) }, modifier = Modifier.testTag("predict-skip")) {
                            Text(stringResource(R.string.predict_skip))
                        }
                    }
                }
                br.com.logibot.game.PredictionUi.Phase.WATCHING -> Text(stringResource(R.string.predict_watching), style = MaterialTheme.typography.bodyMedium)
                br.com.logibot.game.PredictionUi.Phase.RESULT -> {
                    val r = p.result
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(if (r?.correct == true) LogiIcons.Check else LogiIcons.Warning, null)
                        Text(
                            stringResource(if (r?.correct == true) R.string.predict_right else R.string.predict_wrong),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    if (p.bonusClaimed) Text(stringResource(R.string.predict_bonus), style = MaterialTheme.typography.labelLarge)
                    if (r != null && !r.correct) {
                        val text = when (r.surpriseKind) {
                            br.com.logibot.engine.sim.SurpriseKind.PASSED_THROUGH ->
                                stringResource(R.string.predict_surprise_passed, (p.selectedTile?.y ?: 0) + 1, (p.selectedTile?.x ?: 0) + 1)
                            br.com.logibot.engine.sim.SurpriseKind.SETTLED_ELSEWHERE ->
                                stringResource(R.string.predict_surprise_settled, (r.actualTile?.y ?: 0) + 1, (r.actualTile?.x ?: 0) + 1)
                            br.com.logibot.engine.sim.SurpriseKind.UNEXPECTED_ACTIVE -> stringResource(R.string.predict_surprise_active, r.surpriseTerm ?: "")
                            br.com.logibot.engine.sim.SurpriseKind.NEVER_ACTIVE -> stringResource(R.string.predict_surprise_never, r.surpriseTerm ?: "")
                            null -> ""
                        }
                        Text(text, style = MaterialTheme.typography.bodyMedium)
                        r.surpriseIndex?.let { idx ->
                            TextButton(onClick = { onEvent(GameEvent.Seek(idx)) }) { Text(stringResource(R.string.predict_surprise_jump)) }
                        }
                    }
                    TextButton(onClick = { onEvent(GameEvent.DismissPrediction) }) { Text(stringResource(R.string.close)) }
                }
            }
        }
    }
}
