package br.com.logibot.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.logibot.R
import br.com.logibot.ui.components.LightBrainLogo
import br.com.logibot.ui.theme.LogiBotTheme

/** Ponto de entrada com estado (ViewModel). */
@Composable
fun HomeScreen(
    onPlay: (String) -> Unit,
    onChapters: () -> Unit,
    onSettings: () -> Unit,
    onAchievements: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeContent(state = state, onPlay = { onPlay(state.nextLevelId) }, onChapters = onChapters, onSettings = onSettings, onAchievements = onAchievements)
}

/** Conteúdo sem estado: testável em Compose UI tests e previews. */
@Composable
fun HomeContent(
    state: HomeUiState,
    onPlay: () -> Unit,
    onChapters: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onAchievements: () -> Unit = {},
) {
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            LightBrainLogo(
                contentDescription = stringResource(R.string.cd_brain_logo),
                // nunca totalmente apagada: 15% de base + Brilho do capítulo
                glow = 0.15f + 0.85f * state.brainGlow,
                modifier = Modifier.size(160.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.home_tagline),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (state.totalLuz > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.home_total_luz, state.totalLuz),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(32.dp))

            val buttonModifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 56.dp)
            Button(onClick = onPlay, modifier = buttonModifier, enabled = !state.loading) {
                Text(stringResource(R.string.home_play))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onChapters, modifier = buttonModifier) {
                Text(stringResource(R.string.home_chapters))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onAchievements, modifier = buttonModifier) {
                Text(stringResource(R.string.home_achievements))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onSettings, modifier = buttonModifier) {
                Text(stringResource(R.string.home_settings))
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.home_engine_version, state.engineSchema),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview(name = "Home — escuro", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Home — claro", showBackground = true)
@Composable
private fun HomePreview() {
    LogiBotTheme { HomeContent(HomeUiState(loading = false), {}, {}, {}) }
}
