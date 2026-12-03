package br.com.logibot.game.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.logibot.BuildConfig
import br.com.logibot.R
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import br.com.logibot.editor.DragState
import br.com.logibot.game.GhostMode
import br.com.logibot.game.PredictionUi
import br.com.logibot.game.board.BoardOverlay
import br.com.logibot.ui.achievements.titleRes
import br.com.logibot.ui.feedback.FeedbackEffects
import br.com.logibot.ui.brain.StepsHud
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import br.com.logibot.engine.sim.Outcome
import kotlin.math.roundToInt
import br.com.logibot.game.GameEvent
import br.com.logibot.game.GameUiState
import br.com.logibot.game.GameViewModel
import br.com.logibot.game.board.AnimatedBoard
import br.com.logibot.ui.icons.LogiIcons

@Composable
fun GameScreen(
    onBack: () -> Unit,
    onOpenLevel: (String) -> Unit = {},
    onLevels: () -> Unit = onBack,
    viewModel: GameViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FeedbackEffects(viewModel.effects, state.soundEnabled, state.hapticsEnabled)
    GameContent(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        showDebug = BuildConfig.DEBUG,
        onOpenLevel = onOpenLevel,
        onLevels = onLevels,
    )
}

@Composable
fun GameContent(
    state: GameUiState,
    onEvent: (GameEvent) -> Unit,
    onBack: () -> Unit,
    showDebug: Boolean = false,
    onOpenLevel: (String) -> Unit = {},
    onLevels: () -> Unit = onBack,
) {
    val lang = stringResource(R.string.lang_code)
    val level = state.level
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        level?.title?.forLanguage(lang) ?: "",
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.nav_back)) }
                },
                actions = {
                    if (level != null) {
                        IconButton(onClick = { onEvent(GameEvent.ShowHint(true)) }, modifier = Modifier.testTag("hint")) {
                            Icon(LogiIcons.Hint, stringResource(R.string.ctrl_hint))
                        }
                        if (state.availableGhosts.size > 1) {
                            val ghostCd = stringResource(
                                when (state.ghostMode) {
                                    GhostMode.OFF -> R.string.ghost_off
                                    GhostMode.BEST -> R.string.ghost_best
                                    GhostMode.REFERENCE -> R.string.ghost_reference
                                },
                            )
                            IconButton(onClick = { onEvent(GameEvent.CycleGhost) }, modifier = Modifier.testTag("ghost")) {
                                Icon(
                                    LogiIcons.Ghost, ghostCd,
                                    tint = if (state.ghostMode == GhostMode.OFF) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                )
                            }
                            IconButton(onClick = { onEvent(GameEvent.ShowCompare(true)) }, modifier = Modifier.testTag("compare-button")) {
                                Icon(LogiIcons.Compare, stringResource(R.string.compare))
                            }
                        }
                        IconButton(onClick = { onEvent(GameEvent.ToggleInspector) }) { Icon(LogiIcons.Inspect, stringResource(R.string.ctrl_inspector)) }
                        if (showDebug) {
                            TextButton(onClick = { onEvent(GameEvent.LoadReference) }) { Text("REF") }
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.notFound || level == null -> Text(stringResource(R.string.level_not_found), Modifier.align(Alignment.Center))
                else -> GameLayout(state, onEvent)
            }
        }
    }

    val victory = state.victory
    if (state.showVictory && victory != null) {
        VictoryDialog(
            info = victory,
            achievements = state.newAchievements,
            reduceMotion = state.reduceMotion,
            onImprove = { onEvent(GameEvent.DismissVictory) },
            onNext = { onEvent(GameEvent.DismissVictory); onOpenLevel(it) },
            onLevels = { onEvent(GameEvent.DismissVictory); onLevels() },
        )
    }

    if (state.hintOpen && level != null) HintDialog(state, onEvent)
    if (state.compareOpen && level != null) CompareDialog(state, onEvent)
}

@Composable
private fun GameLayout(state: GameUiState, onEvent: (GameEvent) -> Unit) {
    val level = state.level!!
    val worlds = remember(state.trace) { state.trace?.snapshots?.map { it.world } }
    val world = state.world ?: level.initialWorld
    val goalReached = level.goal.isSatisfied(world)
    val headLit by animateFloatAsState(
        if (goalReached) 1f else 0f,
        if (state.reduceMotion) tween(0) else tween(600),
        label = "headLit",
    )
    val board = @Composable { modifier: Modifier ->
        AnimatedBoard(
            worlds = worlds,
            fallback = level.initialWorld,
            index = state.index,
            animationMs = GameViewModel.animationMs(state.speed),
            reduceMotion = state.reduceMotion,
            description = boardDescription(world),
            modifier = modifier.testTag("board"),
            overlay = boardOverlay(state, headLit),
            onTileTap = if (state.prediction?.phase == PredictionUi.Phase.ASKING) { t -> onEvent(GameEvent.PredictTile(t)) } else null,
        )
    }
    val drag = remember { DragState() }
    var rootOffset by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { rootOffset = it.positionInRoot() }) {
        val landscape = maxWidth > maxHeight && maxWidth >= 600.dp
        if (landscape) {
            Row(Modifier.fillMaxSize()) {
                board(Modifier.weight(1f).fillMaxSize().padding(12.dp))
                Column(Modifier.weight(1f).fillMaxSize()) {
                    Hud(state, headLit, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    PlaybackPanel(state, onEvent, Modifier.fillMaxWidth())
                    ProgramPanel(state, onEvent, drag, Modifier.fillMaxWidth().weight(1f))
                    PalettePanel(state, onEvent, drag)
                }
            }
        } else {
            // Retrato: tabuleiro e programa dividem a altura; a paleta fica sempre visível embaixo.
            // Altura do tabuleiro pela proporção do grid (corredores ocupam pouco), até 34% da tela.
            val ratio = level.grid.width / (level.grid.height + 0.22f)
            val boardHeight = minOf((maxWidth - 24.dp) / ratio + 8.dp, maxHeight * 0.42f)
            Column(Modifier.fillMaxSize()) {
                Hud(state, headLit, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                board(Modifier.fillMaxWidth().height(boardHeight).padding(horizontal = 12.dp, vertical = 4.dp))
                HorizontalDivider()
                PlaybackPanel(state, onEvent, Modifier.fillMaxWidth())
                ProgramPanel(state, onEvent, drag, Modifier.fillMaxWidth().weight(1f))
                PalettePanel(state, onEvent, drag)
            }
        }
        // "Fantasma" do bloco sendo arrastado, seguindo o dedo.
        if (drag.draggingId != null) {
            val p = drag.pointer - rootOffset
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                shadowElevation = 6.dp,
                modifier = Modifier.offset { IntOffset(p.x.roundToInt() - 40, p.y.roundToInt() - 90) },
            ) {
                Text(drag.label, Modifier.padding(horizontal = 12.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Fantasma, previsão e modo daltônico sobre o tabuleiro. */
@Composable
private fun boardOverlay(state: GameUiState, headLit: Float): BoardOverlay {
    val p = state.prediction
    // O caminho previsto entregaria a resposta do Modo Prever: some nas fases em que ele pergunta.
    val predictAsks = state.level?.predict?.enabled == true && state.predictSetting
    return BoardOverlay(
        ghost = state.ghostRobot,
        ghostLabel = when (state.ghostMode) {
            GhostMode.BEST -> stringResource(R.string.ghost_label_best)
            GhostMode.REFERENCE -> stringResource(R.string.ghost_label_reference)
            GhostMode.OFF -> ""
        },
        selectableTiles = if (p?.phase == PredictionUi.Phase.ASKING) p.candidateTiles else emptySet(),
        markedTile = p?.selectedTile,
        markCorrect = if (p?.phase == PredictionUi.Phase.RESULT) p.result?.correct else null,
        colorblind = state.colorblind,
        plan = state.plan.takeIf { !predictAsks },
        headLit = headLit,
    )
}

/** Painel de cima: cabeça do Android + Comandos, Passos e Objetivo. */
@Composable
private fun Hud(state: GameUiState, headLit: Float, modifier: Modifier) {
    val level = state.level!!
    val world = state.world ?: level.initialWorld
    val ran = state.trace != null
    StepsHud(
        commandsUsed = state.slotsUsed,
        commandsMax = level.memorySlots,
        commandsTarget = level.parSlots,
        steps = if (ran) state.snapshot?.programTick ?: 0 else state.plan?.steps,
        stepsTarget = level.parTicks,
        stepsPlanned = !ran,
        goalDone = level.goal.satisfiedTerms(world),
        goalTotal = level.goal.totalTerms,
        headLit = headLit,
        modifier = modifier,
    )
}

@Composable
private fun PalettePanel(state: GameUiState, onEvent: (GameEvent) -> Unit, drag: DragState) {
    val level = state.level!!
    HorizontalDivider()
    UndoBar(state, onEvent)
    CommandPalette(
        items = state.paletteItems,
        slotsUsed = state.slotsUsed,
        parSlots = level.parSlots,
        memorySlots = level.memorySlots,
        canAdd = state.canAddBlock,
        drag = drag,
        onInsert = { onEvent(GameEvent.Insert(it)) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

/** Inspetor (opcional) + editor do programa, em área rolável. */
@Composable
private fun ProgramPanel(state: GameUiState, onEvent: (GameEvent) -> Unit, drag: DragState, modifier: Modifier) {
    val level = state.level!!
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(state.inspectorOpen) {
            val snap = state.snapshot
            Inspector(
                world = state.world ?: level.initialWorld,
                index = state.index,
                lastIndex = state.lastIndex,
                programTick = snap?.programTick ?: 0,
                slotsUsed = state.slotsUsed,
                memorySlots = level.memorySlots,
                energyBudget = level.energyBudget,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(stringResource(R.string.program_title), style = MaterialTheme.typography.titleSmall)
        ProgramEditor(
            model = EditorModel(
                tree = state.tree,
                tab = state.tab,
                tabs = state.tabs,
                caret = state.effectiveCaret,
                selected = state.selected,
                activeId = state.activeId,
                pausedId = state.pausedId,
                breakpointIds = state.breakpointIds,
            ),
            drag = drag,
            onEvent = onEvent,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Resultado, linha do tempo e controles de execução. */
@Composable
private fun PlaybackPanel(state: GameUiState, onEvent: (GameEvent) -> Unit, modifier: Modifier) {
    Column(
        modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        PredictionPanel(state, onEvent, Modifier.fillMaxWidth())
        if (state.ghostDiscarded) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.ghost_discarded), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onEvent(GameEvent.DismissGhostNotice) }) { Text(stringResource(R.string.close)) }
                }
            }
        }
        if (state.newAchievements.isNotEmpty() && !state.showVictory) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        state.newAchievements.map { stringResource(it.titleRes()) }.joinToString(" · ") { a -> "★ $a" },
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onEvent(GameEvent.DismissAchievements) }) { Text(stringResource(R.string.close)) }
                }
            }
        }
        if (state.prediction?.phase != PredictionUi.Phase.ASKING) StatusBanner(state)

        // Antes de executar não há linha do tempo: o espaço fica para o programa.
        if (state.trace != null) TimelineScrubber(
            enabled = true,
            index = state.index,
            lastIndex = state.lastIndex,
            markers = state.markers,
            onSeek = { onEvent(GameEvent.Seek(it)) },
            onStart = { onEvent(GameEvent.ToStart) },
            onBack = { onEvent(GameEvent.StepBack) },
            onForward = { onEvent(GameEvent.Step) },
            onEnd = { onEvent(GameEvent.ToEnd) },
            onPreviousEvent = { onEvent(GameEvent.PreviousEvent) },
            onNextEvent = { onEvent(GameEvent.NextEvent) },
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onEvent(GameEvent.RunOrPause) },
                enabled = !state.simulating,
                modifier = Modifier.heightIn(min = 48.dp).testTag("run"),
            ) {
                Icon(if (state.playing) LogiIcons.Pause else LogiIcons.Play, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (state.playing) R.string.ctrl_pause else R.string.ctrl_run))
            }
            IconButton(onClick = { onEvent(GameEvent.Restart) }, enabled = state.trace != null) {
                Icon(LogiIcons.Restart, stringResource(R.string.ctrl_restart))
            }
            val speed = stringResource(state.speed.labelRes())
            val speedCd = stringResource(R.string.ctrl_speed, speed)
            OutlinedButton(
                onClick = { onEvent(GameEvent.CycleSpeed) },
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = speedCd },
            ) { Text(speed) }
            Spacer(Modifier.weight(1f))
        }
    }
}

/** Resultado (vitória/falha com diagnóstico), pausa em breakpoint ou aviso de programa editado. */
@Composable
private fun StatusBanner(state: GameUiState) {
    val outcome = state.outcome
    val cs = MaterialTheme.colorScheme
    val (icon, title, detail) = when {
        outcome == Outcome.Solved -> Triple(
            LogiIcons.Check,
            stringResource(R.string.outcome_solved),
            stringResource(R.string.outcome_solved_detail, state.trace!!.metrics.slotsUsed, state.trace.metrics.ticksUsed),
        )
        outcome is Outcome.Failed -> Triple(
            LogiIcons.Warning,
            stringResource(R.string.outcome_failed_title),
            stringResource(R.string.diagnosis, outcome.tick, stringResource(outcome.reason.messageRes())),
        )
        outcome is Outcome.Timeout -> Triple(
            LogiIcons.Warning,
            stringResource(R.string.outcome_failed_title),
            stringResource(R.string.diagnosis, outcome.tick, stringResource(R.string.fail_timeout)),
        )
        state.pausedAt != null -> Triple(LogiIcons.Breakpoint, stringResource(R.string.paused_breakpoint), "")
        state.trace == null && state.traceInvalidated -> Triple(LogiIcons.Restart, stringResource(R.string.program_edited), "")
        else -> return
    }
    val solved = outcome == Outcome.Solved
    val failed = outcome != null && !solved
    Card(
        colors = CardDefaults.cardColors(
            containerColor = when {
                solved -> cs.tertiaryContainer
                failed -> cs.errorContainer
                else -> cs.surfaceVariant
            },
        ),
        modifier = Modifier.fillMaxWidth().testTag("outcome").semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** "Comando removido · Desfazer" por alguns segundos depois de remover. */
@Composable
private fun UndoBar(state: GameUiState, onEvent: (GameEvent) -> Unit) {
    val undo = state.undo ?: return
    androidx.compose.runtime.LaunchedEffect(undo) {
        kotlinx.coroutines.delay(6_000)
        onEvent(GameEvent.DismissUndo)
    }
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("undo-bar")
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.undo_removed), color = MaterialTheme.colorScheme.inverseOnSurface,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onEvent(GameEvent.Undo) }, modifier = Modifier.heightIn(min = 48.dp).testTag("undo")) {
                Text(stringResource(R.string.undo_action), color = MaterialTheme.colorScheme.inversePrimary)
            }
        }
    }
}
