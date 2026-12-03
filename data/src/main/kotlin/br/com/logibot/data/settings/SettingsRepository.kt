package br.com.logibot.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Fonte única das configurações do jogador. */
interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<AppSettings> =
        dataStore.data.map { it.toAppSettings() }.distinctUntilChanged()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs -> prefs.write(transform(prefs.toAppSettings())) }
    }
}

internal object SettingsKeys {
    val SOUND = booleanPreferencesKey("sound_enabled")
    val HAPTICS = booleanPreferencesKey("haptics_enabled")
    val SPEED = stringPreferencesKey("default_speed")
    val COLORBLIND = booleanPreferencesKey("colorblind_mode")
    val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
    val LANGUAGE = stringPreferencesKey("language")
    val PREDICT = booleanPreferencesKey("predict_enabled")
}

/** Leitura tolerante: chaves ausentes ou valores desconhecidos caem no padrão. */
internal fun Preferences.toAppSettings(): AppSettings {
    val d = AppSettings()
    return AppSettings(
        soundEnabled = this[SettingsKeys.SOUND] ?: d.soundEnabled,
        hapticsEnabled = this[SettingsKeys.HAPTICS] ?: d.hapticsEnabled,
        defaultSpeed = this[SettingsKeys.SPEED]
            ?.let { name -> PlaybackSpeed.entries.firstOrNull { it.name == name } } ?: d.defaultSpeed,
        colorblindMode = this[SettingsKeys.COLORBLIND] ?: d.colorblindMode,
        reduceMotion = this[SettingsKeys.REDUCE_MOTION] ?: d.reduceMotion,
        language = this[SettingsKeys.LANGUAGE]
            ?.let { name -> AppLanguage.entries.firstOrNull { it.name == name } } ?: d.language,
        predictEnabled = this[SettingsKeys.PREDICT] ?: d.predictEnabled,
    )
}

internal fun MutablePreferences.write(s: AppSettings) {
    this[SettingsKeys.SOUND] = s.soundEnabled
    this[SettingsKeys.HAPTICS] = s.hapticsEnabled
    this[SettingsKeys.SPEED] = s.defaultSpeed.name
    this[SettingsKeys.COLORBLIND] = s.colorblindMode
    this[SettingsKeys.REDUCE_MOTION] = s.reduceMotion
    this[SettingsKeys.LANGUAGE] = s.language.name
    this[SettingsKeys.PREDICT] = s.predictEnabled
}
