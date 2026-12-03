package br.com.logibot.data.settings

/** Velocidades de reprodução da simulação (seção 7.1). */
enum class PlaybackSpeed(val multiplier: Float) {
    X0_5(0.5f), X1(1f), X2(2f), X4(4f);
}

/** Idioma do app. SYSTEM segue o aparelho (pt-BR é o padrão quando não há tradução). */
enum class AppLanguage { SYSTEM, PT_BR, EN }

/** Configurações do jogador persistidas no DataStore (seção 12). */
data class AppSettings(
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val defaultSpeed: PlaybackSpeed = PlaybackSpeed.X1,
    val colorblindMode: Boolean = false,
    val reduceMotion: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val predictEnabled: Boolean = true,
)
