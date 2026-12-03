package br.com.logibot.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.logibot.data.levels.LevelRepository
import br.com.logibot.data.progress.ProgressRepository
import br.com.logibot.data.settings.SettingsRepository
import br.com.logibot.engine.Engine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Estado imutável da tela inicial (fluxo unidirecional: VM -> StateFlow -> UI). */
data class HomeUiState(
    val loading: Boolean = true,
    /** Brilho da cabeça no menu = Brilho do capítulo 1 (módulo lâmpada). */
    val brainGlow: Float = 0f,
    val totalLuz: Int = 0,
    /** Primeira fase ainda não resolvida (o "Jogar" continua de onde parou). */
    val nextLevelId: String = "a1-01",
    val reduceMotion: Boolean = false,
    val engineSchema: Int = Engine.LEVEL_SCHEMA_VERSION,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    progressRepository: ProgressRepository,
    levelRepository: LevelRepository,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(
        settingsRepository.settings,
        progressRepository.observeProfile(),
        progressRepository.observeChapterBrilho(),
        progressRepository.observeProgress(),
        flow { emit(levelRepository.levels().map { it.level }) },
    ) { s, profile, brilho, progress, levels ->
        val ordered = levels.sortedWith(compareBy({ it.chapter }, { it.order }))
        HomeUiState(
            loading = false,
            brainGlow = (brilho[1] ?: 0.0).toFloat(),
            totalLuz = profile.totalLuz,
            nextLevelId = (ordered.firstOrNull { progress[it.id]?.completed != true } ?: ordered.lastOrNull())?.id ?: "a1-01",
            reduceMotion = s.reduceMotion,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())
}
