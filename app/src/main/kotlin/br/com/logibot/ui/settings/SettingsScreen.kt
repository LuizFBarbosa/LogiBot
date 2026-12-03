package br.com.logibot.ui.settings

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import br.com.logibot.R
import br.com.logibot.data.settings.AppLanguage
import br.com.logibot.data.settings.AppSettings
import br.com.logibot.data.settings.PlaybackSpeed
import br.com.logibot.data.settings.SettingsRepository
import br.com.logibot.game.ui.labelRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * Idioma por app que funciona em qualquer API (minSdk 26): a escolha fica espelhada em
 * SharedPreferences (leitura síncrona) e é aplicada no attachBaseContext da Activity.
 */
object LocaleStore {
    private const val PREFS = "locale"
    private const val KEY = "lang"

    fun read(context: Context): AppLanguage =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.let { n -> AppLanguage.entries.firstOrNull { it.name == n } } ?: AppLanguage.SYSTEM

    fun write(context: Context, lang: AppLanguage) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, lang.name).apply()
    }

    fun wrap(base: Context): Context {
        val locale = when (read(base)) {
            AppLanguage.SYSTEM -> return base
            AppLanguage.PT_BR -> Locale.forLanguageTag("pt-BR")
            AppLanguage.EN -> Locale.ENGLISH
        }
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(private val repo: SettingsRepository) : ViewModel() {
    val settings: StateFlow<AppSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repo.update(transform) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.nav_back)) } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SwitchRow(stringResource(R.string.set_sound), s.soundEnabled, "set-sound") { v -> viewModel.update { it.copy(soundEnabled = v) } }
            SwitchRow(stringResource(R.string.set_haptics), s.hapticsEnabled, "set-haptics") { v -> viewModel.update { it.copy(hapticsEnabled = v) } }
            SwitchRow(stringResource(R.string.set_colorblind), s.colorblindMode, "set-colorblind") { v -> viewModel.update { it.copy(colorblindMode = v) } }
            SwitchRow(stringResource(R.string.set_reduce_motion), s.reduceMotion, "set-reduce") { v -> viewModel.update { it.copy(reduceMotion = v) } }
            SwitchRow(stringResource(R.string.set_predict), s.predictEnabled, "set-predict") { v -> viewModel.update { it.copy(predictEnabled = v) } }
            HorizontalDivider()
            Text(stringResource(R.string.set_speed), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (sp in PlaybackSpeed.entries) {
                    FilterChip(
                        selected = s.defaultSpeed == sp,
                        onClick = { viewModel.update { it.copy(defaultSpeed = sp) } },
                        label = { Text(stringResource(sp.labelRes())) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            HorizontalDivider()
            Text(stringResource(R.string.set_language), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (lang in AppLanguage.entries) {
                    FilterChip(
                        selected = s.language == lang,
                        onClick = {
                            if (s.language != lang) {
                                viewModel.update { it.copy(language = lang) }
                                LocaleStore.write(context, lang)
                                (context as? Activity)?.recreate()
                            }
                        },
                        label = {
                            Text(
                                stringResource(
                                    when (lang) {
                                        AppLanguage.SYSTEM -> R.string.set_lang_system
                                        AppLanguage.PT_BR -> R.string.set_lang_pt
                                        AppLanguage.EN -> R.string.set_lang_en
                                    },
                                ),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            HorizontalDivider()
            Text(stringResource(R.string.set_privacy), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.set_credits_android), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
