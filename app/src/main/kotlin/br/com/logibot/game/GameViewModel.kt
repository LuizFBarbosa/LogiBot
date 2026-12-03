package br.com.logibot.game

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.logibot.data.levels.LevelRepository
import br.com.logibot.data.progress.Achievement
import br.com.logibot.data.progress.HintRules
import br.com.logibot.data.progress.LevelProgress
import br.com.logibot.data.progress.ProgressRepository
import br.com.logibot.data.settings.PlaybackSpeed
import br.com.logibot.data.settings.SettingsRepository
import br.com.logibot.di.DefaultDispatcher
import br.com.logibot.editor.EditorTree
import br.com.logibot.editor.InsertPoint
import br.com.logibot.editor.NewBlock
import br.com.logibot.editor.Node
import br.com.logibot.editor.NodeKind
import br.com.logibot.engine.Pos
import br.com.logibot.engine.level.Level
import br.com.logibot.engine.level.PredictMode
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.program.CommandType
import br.com.logibot.engine.program.Condition
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.sim.Diagnosis
import br.com.logibot.engine.sim.Diagnostics
import br.com.logibot.engine.sim.Outcome
import br.com.logibot.engine.sim.Prediction
import br.com.logibot.engine.sim.PredictionJudge
import br.com.logibot.engine.sim.Simulator
import br.com.logibot.engine.sim.Snapshot
import br.com.logibot.engine.sim.Trace
import br.com.logibot.engine.world.Robot
import br.com.logibot.engine.world.World
import br.com.logibot.engine.world.WorldEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Estado imutável da tela de jogo. */
data class GameUiState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val level: Level? = null,
    /** Programa em edição (árvore com ids estáveis). */
    val tree: EditorTree = EditorTree(),
    /** Aba do editor: 0 = principal, 1..3 = F1..F3. */
    val tab: Int = 0,
    /** Ponto de inserção atual (onde a paleta insere). null = fim da aba atual. */
    val caret: InsertPoint? = null,
    /** Bloco selecionado (barra de ações). */
    val selected: Long? = null,
    /** null = programa editado desde a última execução (scrubber desabilitado). */
    val trace: Trace? = null,
    val markers: List<TimelineMarker> = emptyList(),
    val index: Int = 0,
    val playing: Boolean = false,
    val simulating: Boolean = false,
    val speed: PlaybackSpeed = PlaybackSpeed.X1,
    val reduceMotion: Boolean = false,
    val colorblind: Boolean = false,
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val breakpointIds: Set<Long> = emptySet(),
    /** Breakpoint em que a reprodução parou (destacado no programa). */
    val pausedAt: BlockPath? = null,
    val inspectorOpen: Boolean = false,
    val hintOpen: Boolean = false,
    /** Havia uma execução e o programa foi editado depois (aviso para executar de novo). */
    val traceInvalidated: Boolean = false,
    /** Hash da fase carregada (gravado com o progresso). */
    val levelHash: String = "",
    /** Melhor resultado salvo desta fase. */
    val best: LevelProgress? = null,
    /** Brilho do capítulo desta fase (0..1): intensidade do módulo da cabeça. */
    val chapterBrilho: Double = 0.0,
    /** Resultado da última vitória (aparece quando a reprodução chega ao fim). */
    val victory: VictoryInfo? = null,
    val victoryDismissed: Boolean = false,
    // ---- Etapa 7: fantasma e comparação
    val ghostMode: GhostMode = GhostMode.OFF,
    val ghostTrace: Trace? = null,
    /** O fantasma salvo foi descartado porque a fase mudou (aviso discreto). */
    val ghostDiscarded: Boolean = false,
    val compareOpen: Boolean = false,
    // ---- Etapa 9: dicas, fusíveis e diagnóstico
    val failedAttempts: Int = 0,
    val hintTimeReached: Boolean = false,
    val hintLevel: Int = 1,
    val fuses: Int = 3,
    val noFuseWarning: Boolean = false,
    // ---- Etapa 10: Prever
    val predictSetting: Boolean = true,
    val prediction: PredictionUi? = null,
    // ---- Etapa 11: conquistas recém-desbloqueadas
    val newAchievements: List<Achievement> = emptyList(),
    // ---- Visual 2.0: caminho previsto do programa em edição
    val plan: PlannedPath? = null,
    /** Última remoção, para "Desfazer" (some na próxima edição). */
    val undo: UndoInfo? = null,
) {
    val program: Program = tree.toProgram()

    val breakpoints: Set<BlockPath> get() = breakpointIds.mapNotNull(tree::pathOf).toSet()

    val snapshot: Snapshot? get() = trace?.snapshots?.getOrNull(index)
    val lastIndex: Int get() = trace?.snapshots?.lastIndex ?: 0
    val atEnd: Boolean get() = trace != null && index >= lastIndex

    /** Mundo mostrado no tabuleiro. */
    val world: World? get() = snapshot?.world ?: level?.initialWorld

    /** Bloco destacado: o que produziu o snapshot atual; na falha, o bloco responsável. */
    val activeBlock: BlockPath?
        get() {
            val t = trace ?: return null
            if (atEnd) (t.outcome as? Outcome.Failed)?.blockPath?.let { return it }
            if (atEnd) (t.outcome as? Outcome.Timeout)?.blockPath?.let { return it }
            return snapshot?.programCounter
        }

    val activeId: Long? get() = activeBlock?.let(tree::idAt)
    val pausedId: Long? get() = pausedAt?.let(tree::idAt)

    /** Resultado visível só quando a reprodução chegou ao fim. */
    val outcome: Outcome? get() = trace?.outcome?.takeIf { atEnd && !playing }

    /** Diagnóstico gratuito depois de uma falha. */
    val diagnosis: Diagnosis? get() = trace?.let(Diagnostics::of)

    /** A tela de vitória está visível? */
    val showVictory: Boolean
        get() = victory != null && !victoryDismissed && outcome == Outcome.Solved &&
            prediction?.phase != PredictionUi.Phase.ASKING

    /** Estado da cabeça: Luz máxima (✓), acima do par (⚠) ou normal. */
    val brainMood: BrainMood
        get() = when {
            outcome == Outcome.Solved && victory?.maxLuz == true -> BrainMood.MAX_LUZ
            level != null && slotsUsed > level.parSlots -> BrainMood.ABOVE_PAR
            else -> BrainMood.NORMAL
        }

    val slotsUsed: Int get() = program.slots
    val canAddBlock: Boolean get() = level != null && program.slots < level.memorySlots

    /** Cursor efetivo: o escolhido ou o fim da aba atual. */
    val effectiveCaret: InsertPoint get() = caret ?: InsertPoint(tab, null, 0, tree.list(tab).size)

    val paletteCommands: List<ActionCommand>
        get() = level?.allowedCommands?.mapNotNull { it.action }.orEmpty()

    /** Itens da paleta (ações, contêineres e chamadas de função permitidos na fase). */
    val paletteItems: List<NewBlock>
        get() {
            val allowed = level?.allowedCommands.orEmpty()
            return buildList {
                paletteCommands.forEach { add(NewBlock.Action(it)) }
                if (CommandType.REPETIR in allowed) add(NewBlock.RepeatN)
                if (CommandType.REPETIR_ATE in allowed) add(NewBlock.RepeatUntilCond())
                if (CommandType.SE in allowed) add(NewBlock.IfCond())
                listOf(CommandType.F1, CommandType.F2, CommandType.F3).forEachIndexed { i, f ->
                    if (f in allowed) add(NewBlock.CallFn(i + 1))
                }
            }
        }

    /** Abas do editor: principal + funções permitidas. */
    val tabs: List<Int>
        get() = listOf(0) + listOf(CommandType.F1, CommandType.F2, CommandType.F3).mapIndexedNotNull { i, f ->
            (i + 1).takeIf { level?.allowedCommands?.contains(f) == true }
        }

    // ---- fantasma
    val availableGhosts: List<GhostMode>
        get() = buildList {
            add(GhostMode.OFF)
            if (best?.bestSolution != null) add(GhostMode.BEST)
            if (best?.completed == true) add(GhostMode.REFERENCE) // sem spoiler: só depois de concluir
        }

    /** Robô fantasma sincronizado pelo índice da linha do tempo. */
    val ghostRobot: Robot?
        get() {
            val g = ghostTrace?.takeIf { ghostMode != GhostMode.OFF } ?: return null
            return g.snapshots[minOf(index, g.snapshots.lastIndex)].world.robots.firstOrNull()
        }

    // ---- dicas
    fun hintAvailability(n: Int): HintRules.Availability =
        HintRules.availability(n, failedAttempts, hintTimeReached, (best?.hintMaxUsed ?: 0) >= 3)

    // ---- prever
    val predictActive: Boolean get() = predictSetting && level?.predict?.enabled == true
}

enum class BrainMood { NORMAL, ABOVE_PAR, MAX_LUZ }

/** Eventos da UI (fluxo unidirecional: UI -> evento -> ViewModel -> StateFlow -> UI). */
sealed interface GameEvent {
    // Edição
    data class AddCommand(val command: ActionCommand) : GameEvent
    data class Insert(val block: NewBlock) : GameEvent
    data class SelectBlock(val id: Long) : GameEvent
    data class SetCaret(val point: InsertPoint) : GameEvent
    data class MoveBlock(val id: Long, val to: InsertPoint) : GameEvent
    data class DeleteBlock(val id: Long) : GameEvent
    data class Shift(val id: Long, val delta: Int) : GameEvent
    data class ChangeTimes(val id: Long, val delta: Int) : GameEvent
    data class CycleCondition(val id: Long) : GameEvent
    data class SelectTab(val function: Int) : GameEvent
    data object RemoveLast : GameEvent
    data object Undo : GameEvent
    data object DismissUndo : GameEvent
    data object ClearProgram : GameEvent
    data object LoadReference : GameEvent

    // Execução e depuração
    data object RunOrPause : GameEvent
    data object Step : GameEvent
    data object StepBack : GameEvent
    data object Restart : GameEvent
    data object ToStart : GameEvent
    data object ToEnd : GameEvent
    data class Seek(val index: Int) : GameEvent
    data object NextEvent : GameEvent
    data object PreviousEvent : GameEvent
    data object CycleSpeed : GameEvent
    data class ToggleBreakpoint(val path: BlockPath) : GameEvent
    data class ToggleBreakpointId(val id: Long) : GameEvent
    data object ToggleInspector : GameEvent
    data object DismissVictory : GameEvent

    // Fantasma e comparação (etapa 7)
    data object CycleGhost : GameEvent
    data class ShowCompare(val visible: Boolean) : GameEvent
    data object DismissGhostNotice : GameEvent

    // Dicas (etapa 9)
    data class ShowHint(val visible: Boolean) : GameEvent
    data class ViewHint(val level: Int) : GameEvent
    data object BuyHint : GameEvent
    data object JumpToDiagnosis : GameEvent

    // Prever (etapa 10)
    data class PredictTile(val tile: Pos) : GameEvent
    data class PredictTerm(val id: String) : GameEvent
    data object ConfirmPrediction : GameEvent
    data object SkipPrediction : GameEvent
    data object DismissPrediction : GameEvent

    data object DismissAchievements : GameEvent
}

@HiltViewModel
class GameViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val levels: LevelRepository,
    private val settings: SettingsRepository,
    private val progress: ProgressRepository,
    @DefaultDispatcher private val simulationDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val levelId: String = checkNotNull(savedStateHandle["levelId"]) { "levelId ausente" }

    private val _state = MutableStateFlow(GameUiState())
    val state: StateFlow<GameUiState> = _state.asStateFlow()

    private val _effects = MutableSharedFlow<GameEffect>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Sons/vibrações de uma vez (a UI decide se toca, conforme as configurações). */
    val effects: SharedFlow<GameEffect> = _effects.asSharedFlow()

    private var playJob: Job? = null
    private var speedChosenByPlayer = false
    private var ghostChecked = false
    private val recorder = VictoryRecorder(levels, progress)

    init {
        // Caminho previsto: re-simula a cada edição (programas são pequenos; roda fora da main).
        viewModelScope.launch {
            // (sem desestruturar no lambda: o LeakDetector do lint quebra com isso)
            _state.map { it.level to it.program }.distinctUntilChanged().collectLatest { input ->
                val lvl = input.first ?: return@collectLatest
                val prog = input.second
                val plan = if (prog.main.isEmpty()) null else withContext(simulationDispatcher) { PlannedPath.of(Simulator.run(lvl, prog)) }
                _state.update { it.copy(plan = plan) }
            }
        }
        viewModelScope.launch {
            val entry = levels.level(levelId)
            _state.update {
                if (entry == null) it.copy(loading = false, notFound = true)
                else it.copy(loading = false, level = entry.level, levelHash = entry.hash)
            }
            if (entry != null) {
                _state.update { it.copy(fuses = progress.profile().fuses) }
                revalidateGhostOnce()
                progress.observeChapterBrilho().collect { b ->
                    _state.update { it.copy(chapterBrilho = b[entry.level.chapter] ?: 0.0) }
                }
            }
        }
        viewModelScope.launch {
            progress.observeProgress().collect { all ->
                _state.update { it.copy(best = all[levelId]) }
                revalidateGhostOnce()
            }
        }
        viewModelScope.launch {
            settings.settings.collect { s ->
                _state.update {
                    it.copy(
                        reduceMotion = s.reduceMotion,
                        colorblind = s.colorblindMode,
                        soundEnabled = s.soundEnabled,
                        hapticsEnabled = s.hapticsEnabled,
                        predictSetting = s.predictEnabled,
                        speed = if (speedChosenByPlayer) it.speed else s.defaultSpeed,
                    )
                }
            }
        }
        // Dica 2 libera depois de 45 s na fase (seção 10).
        viewModelScope.launch {
            delay(HintRules.SECOND_HINT_DELAY_MS)
            _state.update { it.copy(hintTimeReached = true) }
        }
    }

    fun onEvent(event: GameEvent) {
        when (event) {
            is GameEvent.AddCommand -> insert(NewBlock.Action(event.command))
            is GameEvent.Insert -> insert(event.block)
            is GameEvent.SelectBlock -> _state.update { s ->
                if (s.selected == event.id) s.copy(selected = null)
                else {
                    val loc = s.tree.locate(event.id)?.first
                    s.copy(selected = event.id, caret = loc?.copy(index = loc.index + 1) ?: s.caret)
                }
            }
            is GameEvent.SetCaret -> _state.update { it.copy(caret = event.point, selected = null) }
            is GameEvent.MoveBlock -> edit { s -> s.tree.move(event.id, event.to)?.let { Edit(it, caret = null, selected = event.id) } }
            is GameEvent.DeleteBlock -> edit(undoable = true) { s -> s.tree.remove(event.id)?.let { Edit(it, caret = s.caret, selected = null) } }
            is GameEvent.Shift -> edit { s ->
                val (p, _) = s.tree.locate(event.id) ?: return@edit null
                val size = s.tree.listAt(p)!!.size
                val target = p.index + event.delta
                if (target !in 0 until size) return@edit null
                val to = p.copy(index = if (event.delta > 0) target + 1 else target)
                s.tree.move(event.id, to)?.let { Edit(it, caret = null, selected = event.id) }
            }
            is GameEvent.ChangeTimes -> edit { s ->
                s.tree.update(event.id) { n ->
                    if (n.kind != NodeKind.REPEAT) n
                    else n.copy(times = (n.times + event.delta).coerceIn(Node.MIN_TIMES, Node.MAX_TIMES))
                }?.let { Edit(it, caret = s.caret, selected = s.selected) }
            }
            is GameEvent.CycleCondition -> edit { s ->
                s.tree.update(event.id) { n ->
                    val c = n.condition ?: return@update n
                    n.copy(condition = Condition.entries[(c.ordinal + 1) % Condition.entries.size])
                }?.let { Edit(it, caret = s.caret, selected = s.selected) }
            }
            is GameEvent.SelectTab -> _state.update {
                if (event.function in it.tabs) it.copy(tab = event.function, caret = null, selected = null) else it
            }
            GameEvent.Undo -> {
                val u = _state.value.undo ?: return
                edit { Edit(u.tree, caret = u.caret, selected = null) }
                _state.update { it.copy(breakpointIds = u.breakpointIds.filter { id -> it.tree.find(id) != null }.toSet()) }
            }
            GameEvent.DismissUndo -> _state.update { it.copy(undo = null) }
            GameEvent.RemoveLast -> edit(undoable = true) { s ->
                val c = s.effectiveCaret
                val list = s.tree.listAt(c) ?: return@edit null
                val victim = list.getOrNull(c.index - 1) ?: return@edit null
                s.tree.remove(victim.id)?.let { Edit(it, caret = c.copy(index = c.index - 1), selected = null) }
            }
            GameEvent.ClearProgram -> edit(undoable = true) { Edit(EditorTree(), caret = null, selected = null) }
            GameEvent.LoadReference -> edit { s ->
                s.level?.let { Edit(EditorTree.fromProgram(it.referenceSolution), caret = null, selected = null) }
            }
            GameEvent.RunOrPause -> if (_state.value.playing) pause() else run()
            GameEvent.Step -> step()
            GameEvent.StepBack -> seek(_state.value.index - 1)
            GameEvent.Restart, GameEvent.ToStart -> seek(0)
            GameEvent.ToEnd -> seek(_state.value.lastIndex)
            is GameEvent.Seek -> seek(event.index)
            GameEvent.NextEvent -> _state.value.let { s -> Timeline.nextEvent(s.markers, s.index)?.let(::seek) }
            GameEvent.PreviousEvent -> _state.value.let { s -> Timeline.previousEvent(s.markers, s.index)?.let(::seek) }
            GameEvent.CycleSpeed -> {
                speedChosenByPlayer = true
                _state.update { it.copy(speed = PlaybackSpeed.entries[(it.speed.ordinal + 1) % PlaybackSpeed.entries.size]) }
            }
            is GameEvent.ToggleBreakpoint -> _state.value.tree.idAt(event.path)?.let { toggleBreakpoint(it) }
            is GameEvent.ToggleBreakpointId -> toggleBreakpoint(event.id)
            GameEvent.ToggleInspector -> _state.update { it.copy(inspectorOpen = !it.inspectorOpen) }
            GameEvent.DismissVictory -> _state.update { it.copy(victoryDismissed = true) }

            GameEvent.CycleGhost -> cycleGhost()
            is GameEvent.ShowCompare -> _state.update { it.copy(compareOpen = event.visible) }
            GameEvent.DismissGhostNotice -> _state.update { it.copy(ghostDiscarded = false) }

            is GameEvent.ShowHint -> {
                _state.update { it.copy(hintOpen = event.visible, noFuseWarning = false) }
                if (event.visible) viewHint(_state.value.hintLevel)
            }
            is GameEvent.ViewHint -> viewHint(event.level)
            GameEvent.BuyHint -> buyHint()
            GameEvent.JumpToDiagnosis -> _state.value.diagnosis?.let { seek(it.snapshotIndex) }

            is GameEvent.PredictTile -> _state.update { s ->
                val p = s.prediction ?: return@update s
                if (p.phase != PredictionUi.Phase.ASKING || event.tile !in p.candidateTiles) s
                else s.copy(prediction = p.copy(selectedTile = event.tile))
            }
            is GameEvent.PredictTerm -> _state.update { s ->
                val p = s.prediction ?: return@update s
                if (p.phase != PredictionUi.Phase.ASKING || event.id !in p.terms) s
                else s.copy(prediction = p.copy(selectedTerms = if (event.id in p.selectedTerms) p.selectedTerms - event.id else p.selectedTerms + event.id))
            }
            GameEvent.ConfirmPrediction -> confirmPrediction()
            GameEvent.SkipPrediction -> {
                _state.update { it.copy(prediction = null) }
                play()
            }
            GameEvent.DismissPrediction -> _state.update { it.copy(prediction = null) }
            GameEvent.DismissAchievements -> _state.update { it.copy(newAchievements = emptyList()) }
        }
    }

    private fun toggleBreakpoint(id: Long) = _state.update {
        it.copy(breakpointIds = if (id in it.breakpointIds) it.breakpointIds - id else it.breakpointIds + id)
    }

    private class Edit(val tree: EditorTree, val caret: InsertPoint?, val selected: Long?)

    private fun insert(block: NewBlock) {
        edit { s ->
            if (!s.canAddBlock) return@edit null
            if (block is NewBlock.Action && block.command !in s.paletteCommands) return@edit null
            if (block !in s.paletteItems) return@edit null
            val (t0, node) = s.tree.create(block)
            val at = s.effectiveCaret
            val t1 = t0.insert(at, node) ?: return@edit null
            // Contêiner novo: o cursor entra no corpo dele; senão, avança.
            val caret = if (node.isContainer) InsertPoint(at.function, node.id, 0, 0) else at.copy(index = at.index + 1)
            Edit(t1, caret, null)
        }
        _effects.tryEmit(GameEffect.CLICK)
    }

    /** Editar o programa invalida o Trace (o scrubber fica desabilitado até novo Executar). */
    private fun edit(undoable: Boolean = false, transform: (GameUiState) -> Edit?) {
        pause()
        _state.update { s ->
            val e = transform(s) ?: return@update s
            if (e.tree == s.tree && e.caret == s.caret && e.selected == s.selected) return@update s
            val caret = e.caret?.takeIf { e.tree.listAt(it) != null }
                ?.let { it.copy(index = it.index.coerceIn(0, e.tree.listAt(it)!!.size)) }
            val changed = e.tree.toProgram() != s.program
            s.copy(
                tree = e.tree,
                caret = caret,
                selected = e.selected?.takeIf { e.tree.find(it) != null },
                breakpointIds = s.breakpointIds.filter { e.tree.find(it) != null }.toSet(),
                trace = if (changed) null else s.trace,
                traceInvalidated = if (changed) s.trace != null || s.traceInvalidated else s.traceInvalidated,
                markers = if (changed) emptyList() else s.markers,
                index = if (changed) 0 else s.index,
                pausedAt = if (changed) null else s.pausedAt,
                prediction = if (changed) null else s.prediction,
                undo = when {
                    undoable && e.tree != s.tree -> UndoInfo(s.tree, s.caret, s.breakpointIds)
                    e.tree != s.tree -> null
                    else -> s.undo
                },
            )
        }
    }

    private fun run() {
        viewModelScope.launch {
            val fresh = _state.value.trace == null
            val trace = _state.value.trace ?: simulate() ?: return@launch
            if (_state.value.index >= trace.snapshots.lastIndex) _state.update { it.copy(index = 0, pausedAt = null) }
            // Modo Prever: antes de reproduzir uma execução nova, pergunta o que vai acontecer.
            if (fresh && _state.value.predictActive) {
                askPrediction(trace)
                return@launch
            }
            play()
        }
    }

    private fun step() {
        viewModelScope.launch {
            pause()
            val trace = _state.value.trace ?: simulate() ?: return@launch
            _state.update { it.copy(index = (it.index + 1).coerceAtMost(trace.snapshots.lastIndex), pausedAt = null) }
            emitEventsAt(_state.value.index)
        }
    }

    private fun seek(index: Int) {
        pause()
        _state.update { s ->
            if (s.trace == null) s else s.copy(index = index.coerceIn(0, s.lastIndex), pausedAt = null)
        }
    }

    private fun pause() {
        playJob?.cancel()
        playJob = null
        _state.update { if (it.playing) it.copy(playing = false) else it }
    }

    /** Simulação completa e antecipada fora da main thread. */
    private suspend fun simulate(): Trace? {
        val s = _state.value
        val level = s.level ?: return null
        val program = s.program
        _state.update { it.copy(simulating = true) }
        val trace = withContext(simulationDispatcher) { Simulator.run(level, program) }
        var accepted = false
        _state.update {
            if (it.program != program) it.copy(simulating = false) // editado durante a simulação
            else {
                accepted = true
                it.copy(
                    trace = trace, markers = Timeline.markers(trace), index = 0, simulating = false, pausedAt = null,
                    traceInvalidated = false, victory = null, victoryDismissed = false, prediction = null,
                    failedAttempts = it.failedAttempts + if (trace.outcome == Outcome.Solved) 0 else 1,
                )
            }
        }
        // Resolveu: grava o progresso já (a tela de vitória aparece quando a reprodução chegar ao fim).
        if (accepted && trace.outcome == Outcome.Solved) {
            val info = recorder.record(level, s.levelHash, program, trace)
            val fresh = progress.refreshAchievements()
            val fuses = progress.profile().fuses
            _state.update {
                if (it.trace === trace) it.copy(victory = info, newAchievements = it.newAchievements + fresh, fuses = fuses) else it
            }
        }
        return trace.takeIf { accepted }
    }

    private fun play() {
        playJob?.cancel()
        val resumeFrom = _state.value.index.takeIf { _state.value.pausedAt != null }
        _state.update { it.copy(playing = true, pausedAt = null) }
        playJob = viewModelScope.launch {
            while (true) {
                val s = _state.value
                val trace = s.trace ?: break
                if (s.index >= trace.snapshots.lastIndex) break
                val next = s.index + 1
                if (s.index != resumeFrom && Timeline.shouldPauseBefore(trace, next, s.breakpoints)) {
                    _state.update { it.copy(pausedAt = Timeline.breakpointAt(trace, next, it.breakpoints)) }
                    break
                }
                delay(tickIntervalMs(s.speed))
                _state.update { it.copy(index = next) }
                emitEventsAt(next)
            }
            _state.update { it.copy(playing = false) }
            onPlaybackEnded()
        }
    }

    /** Sons/vibrações do snapshot que acabou de aparecer. */
    private fun emitEventsAt(index: Int) {
        val s = _state.value.trace?.snapshots?.getOrNull(index) ?: return
        val effect = s.events.firstNotNullOfOrNull { e ->
            when (e) {
                is WorldEvent.ActionFailed -> GameEffect.FAIL
                is WorldEvent.ReceiverActivated, is WorldEvent.Activated -> GameEffect.ACTIVATE
                is WorldEvent.SpherePicked -> GameEffect.PICK
                is WorldEvent.SphereDropped -> GameEffect.DROP
                is WorldEvent.Toggled -> GameEffect.TOGGLE
                else -> null
            }
        } ?: if (!s.settling) GameEffect.STEP else null
        effect?.let { _effects.tryEmit(it) }
    }

    private fun onPlaybackEnded() {
        val s = _state.value
        val trace = s.trace ?: return
        if (!s.atEnd) return
        val p = s.prediction
        if (p != null && p.phase == PredictionUi.Phase.WATCHING) {
            _state.update { it.copy(prediction = p.copy(phase = PredictionUi.Phase.RESULT)) }
            // Errou: salta para o ponto de surpresa.
            val r = p.result
            if (r != null && !r.correct) r.surpriseIndex?.let { idx -> seek(idx) }
        }
        _effects.tryEmit(if (trace.outcome == Outcome.Solved) GameEffect.WIN else GameEffect.FAIL)
    }

    // ---------------------------------------------------------------- Prever (etapa 10)

    private fun askPrediction(trace: Trace) {
        val level = _state.value.level ?: return
        val cfg = level.predict
        val mode = cfg.mode ?: return play()
        val sphere = cfg.target?.removePrefix("sphere:")?.toIntOrNull() ?: 0
        _state.update {
            it.copy(
                prediction = PredictionUi(
                    mode = mode,
                    sphere = sphere,
                    candidateTiles = if (mode == PredictMode.SPHERE_FINAL_TILE) PredictionJudge.candidateTiles(level) else emptySet(),
                    terms = if (mode == PredictMode.RECEIVERS_ACTIVE) PredictionJudge.terms(level) else emptyList(),
                ),
                index = 0,
            )
        }
    }

    private fun confirmPrediction() {
        val s = _state.value
        val p = s.prediction ?: return
        val trace = s.trace ?: return
        if (p.phase != PredictionUi.Phase.ASKING || !p.canConfirm) return
        val guess = when (p.mode) {
            PredictMode.SPHERE_FINAL_TILE -> Prediction.SphereTile(p.sphere, p.selectedTile!!)
            PredictMode.RECEIVERS_ACTIVE -> Prediction.ActiveTerms(p.selectedTerms)
        }
        val result = PredictionJudge.judge(trace, guess)
        _state.update { it.copy(prediction = p.copy(phase = PredictionUi.Phase.WATCHING, result = result)) }
        viewModelScope.launch {
            val bonus = progress.recordPrediction(levelId, s.levelHash, result.correct)
            val fresh = progress.refreshAchievements()
            _state.update { st ->
                st.copy(
                    prediction = st.prediction?.copy(bonusClaimed = bonus),
                    newAchievements = st.newAchievements + fresh,
                )
            }
        }
        play()
    }

    // ---------------------------------------------------------------- Dicas (etapa 9)

    private fun viewHint(n: Int) {
        val s = _state.value
        val level = s.level ?: return
        when (s.hintAvailability(n)) {
            HintRules.Availability.LOCKED -> return
            HintRules.Availability.NEEDS_FUSE -> {
                _state.update { it.copy(hintLevel = n) } // mostra a oferta de comprar com fusível
                return
            }
            HintRules.Availability.FREE -> {
                _state.update { it.copy(hintLevel = n) }
                viewModelScope.launch { progress.recordHintUsed(level.id, s.levelHash, n) }
            }
        }
    }

    private fun buyHint() {
        val s = _state.value
        val level = s.level ?: return
        if (s.hintAvailability(3) != HintRules.Availability.NEEDS_FUSE) return
        viewModelScope.launch {
            if (progress.useFuse()) {
                progress.recordHintUsed(level.id, s.levelHash, 3)
                _state.update { it.copy(fuses = progress.profile().fuses, hintLevel = 3, noFuseWarning = false) }
            } else {
                _state.update { it.copy(noFuseWarning = true) }
            }
        }
    }

    // ---------------------------------------------------------------- Fantasma (etapa 7)

    private fun cycleGhost() {
        val s = _state.value
        val options = s.availableGhosts
        val next = options[(options.indexOf(s.ghostMode).coerceAtLeast(0) + 1) % options.size]
        val level = s.level ?: return
        val program = when (next) {
            GhostMode.OFF -> null
            GhostMode.BEST -> s.best?.bestSolution
            GhostMode.REFERENCE -> level.referenceSolution
        }
        _state.update { it.copy(ghostMode = next, ghostTrace = null) }
        if (program != null) {
            viewModelScope.launch {
                // O fantasma é re-simulado (determinístico); não guardamos snapshots.
                val t = withContext(simulationDispatcher) { Simulator.run(level, program) }
                _state.update { if (it.ghostMode == next) it.copy(ghostTrace = t) else it }
            }
        }
    }

    /** Fase mudou (hash diferente)? Re-simula a melhor solução: mantém se ainda resolve, senão descarta. */
    private suspend fun revalidateGhostOnce() {
        val s = _state.value
        val level = s.level ?: return
        val best = s.best ?: return
        if (ghostChecked) return
        ghostChecked = true
        val program = best.bestSolution ?: return
        if (best.levelHash == s.levelHash) return
        val t = withContext(simulationDispatcher) { Simulator.run(level, program) }
        if (t.outcome == Outcome.Solved) {
            progress.revalidate(level.id, s.levelHash)
        } else {
            progress.discardBest(level.id)
            _state.update { it.copy(ghostDiscarded = true, ghostMode = GhostMode.OFF, ghostTrace = null) }
        }
    }

    companion object {
        /** Intervalo entre ticks em 1x; a interpolação visual dura [ANIMATION_MS] / velocidade. */
        const val BASE_TICK_MS = 450L
        const val ANIMATION_MS = 250

        fun tickIntervalMs(speed: PlaybackSpeed): Long = (BASE_TICK_MS / speed.multiplier).toLong()
        fun animationMs(speed: PlaybackSpeed): Int = (ANIMATION_MS / speed.multiplier).toInt()
    }
}
