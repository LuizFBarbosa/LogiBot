package br.com.logibot.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * Cabeça do Android ("Cérebro de Luz") desenhada em Canvas — arte original, sem bitmaps.
 * [glow] (0..1) controla a intensidade da lâmpada; na etapa 6 passa a ser o Brilho real.
 */
@Composable
fun LightBrainLogo(
    contentDescription: String,
    modifier: Modifier = Modifier,
    glow: Float = 1f,
) {
    val light = MaterialTheme.colorScheme.primary
    val circuit = MaterialTheme.colorScheme.secondary
    val shell = MaterialTheme.colorScheme.surfaceVariant
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    val g = glow.coerceIn(0f, 1f)

    Canvas(modifier.semantics { this.contentDescription = contentDescription }) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.035f

        // Halo da lâmpada
        val bulbCenter = Offset(w / 2f, h * 0.2f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(light.copy(alpha = 0.55f * g), light.copy(alpha = 0f)),
                center = bulbCenter,
                radius = w * 0.32f,
            ),
            radius = w * 0.32f,
            center = bulbCenter,
        )
        // Antena + lâmpada
        drawLine(outline, Offset(w / 2f, h * 0.3f), Offset(w / 2f, h * 0.38f), strokeWidth = stroke)
        drawCircle(light.copy(alpha = 0.35f + 0.65f * g), radius = w * 0.09f, center = bulbCenter)
        drawCircle(outline, radius = w * 0.09f, center = bulbCenter, style = Stroke(stroke))

        // Cabeça
        val headTopLeft = Offset(w * 0.14f, h * 0.38f)
        val headSize = Size(w * 0.72f, h * 0.52f)
        val corner = CornerRadius(w * 0.12f)
        drawRoundRect(shell, headTopLeft, headSize, corner)
        drawRoundRect(outline, headTopLeft, headSize, corner, style = Stroke(stroke))

        // Olhos (círculos — forma, não só cor)
        val eyeY = h * 0.6f
        listOf(w * 0.36f, w * 0.64f).forEach { x ->
            drawCircle(light.copy(alpha = 0.3f + 0.7f * g), radius = w * 0.075f, center = Offset(x, eyeY))
        }
        // "Boca" de LEDs de memória
        val ledY = h * 0.78f
        repeat(4) { i ->
            val x = w * (0.32f + i * 0.12f)
            drawRoundRect(
                color = circuit,
                topLeft = Offset(x - w * 0.035f, ledY - h * 0.02f),
                size = Size(w * 0.07f, h * 0.04f),
                cornerRadius = CornerRadius(w * 0.01f),
            )
        }
    }
}
