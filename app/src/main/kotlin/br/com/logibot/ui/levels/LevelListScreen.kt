package br.com.logibot.ui.levels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import br.com.logibot.BuildConfig
import br.com.logibot.R
import br.com.logibot.data.levels.LevelRepository
import br.com.logibot.data.progress.LevelProgress
import br.com.logibot.data.progress.ProgressRepository
import br.com.logibot.data.progress.ProgressRules
import br.com.logibot.engine.level.BrainModule
import br.com.logibot.engine.level.Chapter
import br.com.logibot.engine.level.Level
import br.com.logibot.engine.level.ProgressView
import br.com.logibot.engine.metrics.BrainMetrics
import br.com.logibot.game.BrainMood
import br.com.logibot.game.ui.Stars
import br.com.logibot.ui.brain.LightBrainHead
import br.com.logibot.ui.icons.LogiIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import kotlin.math.roundToInt

data class LevelRow(val level: Level, val progress: LevelProgress?, val unlocked: Boolean)

data class ChapterSection(
    val chapter: Chapter,
    val brilho: Double,
    val rows: List<LevelRow>,
    val terminals: List<br.com.logibot.engine.level.Terminal>,
)

/** Desbloqueio sequencial: a primeira fase e qualquer fase cuja anterior foi concluída. */
object Unlocking {
    fun unlocked(ordered: List<Level>, progress: Map<String, LevelProgress>, all: Boolean = false): Set<String> =
        ordered.filterIndexed { i, _ -> all || i == 0 || progress[ordered[i - 1].id]?.completed == true }.map { it.id }.toSet()
}

/** Mapa de capítulos (seção 13/14.11): módulos da cabeça, Brilho, fases e terminais liberados. */
@HiltViewModel
class LevelListViewModel @Inject constructor(repo: LevelRepository, progress: ProgressRepository) : ViewModel() {
    val sections: StateFlow<List<ChapterSection>> = combine(
        flow { emit(repo.levels().map { it.level } to repo.chapters()) },
        progress.observeProgress(),
    ) { (levels, chapters), p ->
        val ordered = levels.sortedWith(compareBy({ it.chapter }, { it.order }))
        val open = Unlocking.unlocked(ordered, p, all = BuildConfig.DEBUG)
        val brilho = ProgressRules.chapterBrilho(levels, p)
        val view = object : ProgressView {
            override fun isLevelCompleted(levelId: String) = p[levelId]?.completed == true
            override fun chapterBrilho(chapter: Int) = brilho[chapter] ?: 0.0
        }
        chapters.map { ch ->
            ChapterSection(
                chapter = ch,
                brilho = brilho[ch.number] ?: 0.0,
                rows = ordered.filter { it.chapter == ch.number }.map { LevelRow(it, p[it.id], it.id in open) },
                terminals = ch.unlockedTerminals(view),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LevelListScreen(
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: LevelListViewModel = hiltViewModel(),
) {
    val sections by viewModel.sections.collectAsStateWithLifecycle()
    val lang = stringResource(R.string.lang_code)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.map_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.nav_back)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).testTag("chapter-map"), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            items(sections, key = { it.chapter.number }) { sec ->
                ChapterCard(sec, lang, onOpen)
                Spacer(Modifier.size(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChapterCard(sec: ChapterSection, lang: String, onOpen: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val evolved = BrainMetrics.moduleEvolved(sec.brilho)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LightBrainHead(
                    eyes = sec.brilho.toFloat(), module = sec.brilho.toFloat(),
                    mood = if (evolved) BrainMood.MAX_LUZ else BrainMood.NORMAL, pulse = 1f,
                    modifier = Modifier.size(56.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.map_chapter, sec.chapter.number, sec.chapter.title.forLanguage(lang)),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    val module = stringResource(
                        when (sec.chapter.brainModule) {
                            BrainModule.BULB -> R.string.map_module_bulb
                            BrainModule.EYES -> R.string.map_module_eyes
                            BrainModule.ANTENNA -> R.string.map_module_antenna
                            BrainModule.MEMORY -> R.string.map_module_memory
                            BrainModule.EMPATHY -> R.string.map_module_empathy
                        },
                    )
                    Text(
                        module + if (evolved) " · " + stringResource(R.string.map_evolved) else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(stringResource(R.string.map_brilho, (sec.brilho * 100).roundToInt()), style = MaterialTheme.typography.labelMedium)
                    LinearProgressIndicator(progress = { sec.brilho.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (row in sec.rows) LevelNode(row, lang, onOpen)
            }
            Text(stringResource(R.string.map_terminals), style = MaterialTheme.typography.titleSmall)
            if (sec.terminals.isEmpty()) {
                Text(stringResource(R.string.map_no_terminals), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            for (t in sec.terminals) {
                Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHighest)) {
                    Row(Modifier.padding(10.dp)) {
                        Icon(LogiIcons.Terminal, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(t.text.forLanguage(lang), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun LevelNode(row: LevelRow, lang: String, onOpen: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val l = row.level
    val p = row.progress?.takeIf { it.completed }
    val title = "${l.id} ${l.title.forLanguage(lang)}"
    val status = when {
        !row.unlocked -> stringResource(R.string.map_level_locked, title)
        p != null -> "$title. " + stringResource(R.string.level_progress_cd, p.stars, ProgressRules.displayLuz(p))
        else -> "$title. " + stringResource(R.string.level_not_done)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(72.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = row.unlocked, role = Role.Button) { onOpen(l.id) }
            .semantics(mergeDescendants = true) { contentDescription = status }
            .testTag("level-${l.id}")
            .padding(4.dp),
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(if (p != null) cs.primaryContainer else cs.surfaceVariant)
                .border(2.dp, if (row.unlocked) cs.primary else cs.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (row.unlocked) Text("${l.order}", style = MaterialTheme.typography.titleMedium)
            else Icon(LogiIcons.Lock, null, tint = cs.outline)
        }
        if (p != null) Stars(p.stars, size = 14) else Spacer(Modifier.size(14.dp))
    }
}
