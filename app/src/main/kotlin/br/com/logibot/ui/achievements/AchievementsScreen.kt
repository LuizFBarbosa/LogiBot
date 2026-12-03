package br.com.logibot.ui.achievements

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import br.com.logibot.R
import br.com.logibot.data.progress.Achievement
import br.com.logibot.data.progress.ProgressRepository
import br.com.logibot.ui.icons.LogiIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@StringRes
fun Achievement.titleRes(): Int = when (this) {
    Achievement.PRIMEIRA_FAISCA -> R.string.ach_primeira_faisca
    Achievement.TRES_ESTRELAS -> R.string.ach_tres_estrelas
    Achievement.CINCO_PERFEITAS -> R.string.ach_cinco_perfeitas
    Achievement.SEM_DICAS -> R.string.ach_sem_dicas
    Achievement.CAPITULO_1 -> R.string.ach_capitulo_1
    Achievement.CAPITULO_2 -> R.string.ach_capitulo_2
    Achievement.CAPITULO_3 -> R.string.ach_capitulo_3
    Achievement.MODULO_EVOLUIDO -> R.string.ach_modulo_evoluido
    Achievement.INTUICAO -> R.string.ach_intuicao
    Achievement.CEREBRO_COMPLETO -> R.string.ach_cerebro_completo
}

@StringRes
fun Achievement.descRes(): Int = when (this) {
    Achievement.PRIMEIRA_FAISCA -> R.string.ach_primeira_faisca_d
    Achievement.TRES_ESTRELAS -> R.string.ach_tres_estrelas_d
    Achievement.CINCO_PERFEITAS -> R.string.ach_cinco_perfeitas_d
    Achievement.SEM_DICAS -> R.string.ach_sem_dicas_d
    Achievement.CAPITULO_1 -> R.string.ach_capitulo_1_d
    Achievement.CAPITULO_2 -> R.string.ach_capitulo_2_d
    Achievement.CAPITULO_3 -> R.string.ach_capitulo_3_d
    Achievement.MODULO_EVOLUIDO -> R.string.ach_modulo_evoluido_d
    Achievement.INTUICAO -> R.string.ach_intuicao_d
    Achievement.CEREBRO_COMPLETO -> R.string.ach_cerebro_completo_d
}

@HiltViewModel
class AchievementsViewModel @Inject constructor(progress: ProgressRepository) : ViewModel() {
    val unlocked: StateFlow<Set<String>> =
        progress.observeAchievements().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
}

@Composable
fun AchievementsScreen(onBack: () -> Unit, viewModel: AchievementsViewModel = hiltViewModel()) {
    val unlocked by viewModel.unlocked.collectAsStateWithLifecycle()
    val locked = stringResource(R.string.achievement_locked)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.achievements_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.nav_back)) } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(Achievement.entries) { a ->
                val on = a.id in unlocked
                val title = stringResource(a.titleRes())
                val desc = stringResource(a.descRes())
                ListItem(
                    leadingContent = {
                        Icon(
                            if (on) LogiIcons.Trophy else LogiIcons.Lock, null,
                            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        )
                    },
                    headlineContent = { Text(title) },
                    supportingContent = { Text(desc) },
                    modifier = Modifier.heightIn(min = 56.dp).semantics(mergeDescendants = true) {
                        contentDescription = if (on) "$title. $desc" else "$title, $locked. $desc"
                    },
                )
                HorizontalDivider()
            }
        }
    }
}
