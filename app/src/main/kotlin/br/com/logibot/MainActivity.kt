package br.com.logibot

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import br.com.logibot.navigation.LogiBotNavHost
import br.com.logibot.ui.theme.LogiBotTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** Aplica o idioma escolhido nas Configurações (funciona em qualquer versão do Android). */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(br.com.logibot.ui.settings.LocaleStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LogiBotTheme {
                LogiBotNavHost()
            }
        }
    }
}
