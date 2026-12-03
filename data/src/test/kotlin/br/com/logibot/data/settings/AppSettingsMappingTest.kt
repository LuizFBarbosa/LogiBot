package br.com.logibot.data.settings

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AppSettingsMappingTest {

    @Test
    fun `preferencias vazias resultam nos padroes`() {
        assertEquals(AppSettings(), mutablePreferencesOf().toAppSettings())
    }

    @Test
    fun `escrever e ler preserva todos os campos`() {
        val custom = AppSettings(
            soundEnabled = false,
            hapticsEnabled = false,
            defaultSpeed = PlaybackSpeed.X4,
            colorblindMode = true,
            reduceMotion = true,
            language = AppLanguage.EN,
            predictEnabled = false,
        )
        val prefs = mutablePreferencesOf().apply { write(custom) }
        assertEquals(custom, prefs.toAppSettings())
    }

    @Test
    fun `valor desconhecido de enum cai no padrao`() {
        val prefs = mutablePreferencesOf(stringPreferencesKey("default_speed") to "X99")
        assertEquals(PlaybackSpeed.X1, prefs.toAppSettings().defaultSpeed)
    }
}
