package br.com.logibot.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = LightAmber,
    onPrimary = LightAmberDeep,
    primaryContainer = Color(0xFF5C3B00),
    onPrimaryContainer = Color(0xFFFFDDB3),
    secondary = CircuitCyan,
    onSecondary = CircuitCyanDeep,
    secondaryContainer = Color(0xFF0F4C46),
    onSecondaryContainer = Color(0xFFA6F0E6),
    tertiary = SignalGreen,
    onTertiary = SignalGreenDeep,
    tertiaryContainer = Color(0xFF1F4A0A),
    onTertiaryContainer = Color(0xFFC6F2A0),
    error = FaultRed,
    onError = FaultRedDeep,
    errorContainer = Color(0xFF5C1A16),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Graphite900,
    onBackground = Steel100,
    surface = Graphite900,
    onSurface = Steel100,
    surfaceVariant = Graphite700,
    onSurfaceVariant = Steel200,
    surfaceContainerLowest = Color(0xFF0B0F13),
    surfaceContainerLow = Color(0xFF151B22),
    surfaceContainer = Graphite800,
    surfaceContainerHigh = Color(0xFF212932),
    surfaceContainerHighest = Graphite700,
    outline = Graphite600,
    outlineVariant = Color(0xFF2E3843),
)

private val LightColors = lightColorScheme(
    primary = AmberInk,
    onPrimary = PaperSurface,
    primaryContainer = Color(0xFFFFDDB3),
    onPrimaryContainer = Color(0xFF2B1A00),
    secondary = CyanInk,
    onSecondary = PaperSurface,
    secondaryContainer = Color(0xFFCFF1EC),
    onSecondaryContainer = Color(0xFF00201D),
    tertiary = GreenInk,
    onTertiary = PaperSurface,
    tertiaryContainer = Color(0xFFD3F0B8),
    onTertiaryContainer = Color(0xFF0F2400),
    error = RedInk,
    onError = PaperSurface,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = PaperVariant,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = PaperSurface,
    surfaceContainer = Color(0xFFF0ECE3),
    surfaceContainerHigh = Color(0xFFEAE5DA),
    surfaceContainerHighest = PaperVariant,
    outline = Color(0xFF75777C),
    outlineVariant = Color(0xFFC9C4B8),
)

/**
 * Tema do LogiBot. Sem cores dinâmicas (Material You): a identidade da fábrica e os
 * contrastes AA precisam ser estáveis em todos os aparelhos.
 */
@Composable
fun LogiBotTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = LogiBotTypography,
        content = content,
    )
}
