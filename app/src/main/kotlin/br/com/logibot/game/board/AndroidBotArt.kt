package br.com.logibot.game.board

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp

/**
 * Robô no estilo do mascote do Android (cabeça em meia-lua com antenas, corpo, braços e pernas).
 * O robô Android é reproduzido/modificado a partir de trabalho criado e compartilhado pelo Google,
 * usado conforme os termos da licença Creative Commons 3.0 Attribution.
 *
 * Só a CABEÇA acende ([headLit] 0..1): apagada é verde-escuro com olhos escuros; acesa ganha
 * halo, verde brilhante e olhos brancos.
 */
object AndroidBotArt {
    val BODY = Color(0xFF3DDC84)
    val BODY_SHADE = Color(0xFF2BB36A)
    val HEAD_OFF = Color(0xFF2E6B4C)
    val HEAD_ON = Color(0xFF8CFFC0)
    val EYE_OFF = Color(0xFF173827)
    val EYE_ON = Color.White
    val GLOW = Color(0xFF7CFFB2)

    /** Altura total relativa à unidade [u] (largura do corpo), com antenas e pernas. */
    const val HEIGHT_U = 1.78f

    /**
     * Desenha o robô inteiro com a base (pés) em [feet].
     * [lookX]/[lookY] (-1..1) deslocam os olhos para a direção do olhar; [back] = de costas (sem olhos).
     */
    fun DrawScope.drawAndroidBot(
        path: Path,
        feet: Offset,
        u: Float,
        headLit: Float,
        lookX: Float,
        lookY: Float,
        back: Boolean,
        bob: Float = 0f,
    ) {
        val cx = feet.x
        val legH = 0.3f * u
        val bodyH = 0.78f * u
        val bodyTop = feet.y - legH * 0.75f - bodyH - bob
        // pernas
        for (sx in floatArrayOf(-0.22f, 0.22f)) {
            drawRoundRect(BODY_SHADE, Offset(cx + sx * u - 0.1f * u, bodyTop + bodyH - 0.1f * u), Size(0.2f * u, legH + 0.1f * u), CornerRadius(0.1f * u))
        }
        // braços
        for (side in intArrayOf(-1, 1)) {
            val ax = cx + side * (0.5f * u + 0.07f * u + 0.1f * u)
            drawRoundRect(BODY_SHADE, Offset(ax - 0.1f * u, bodyTop + 0.04f * u), Size(0.2f * u, 0.56f * u), CornerRadius(0.1f * u))
        }
        // corpo: topo reto, cantos de baixo arredondados
        path.reset()
        path.addRoundRect(
            RoundRect(
                Rect(cx - 0.5f * u, bodyTop, cx + 0.5f * u, bodyTop + bodyH),
                topLeft = CornerRadius.Zero, topRight = CornerRadius.Zero,
                bottomLeft = CornerRadius(0.16f * u), bottomRight = CornerRadius(0.16f * u),
            ),
        )
        drawPath(path, BODY)
        // cabeça
        val headBase = Offset(cx, bodyTop - 0.07f * u)
        drawAndroidHead(path, headBase, u, headLit, lookX, lookY, back)
    }

    /** Só a cabeça (meia-lua + antenas + olhos), com a base reta em [base] e largura [u]. */
    fun DrawScope.drawAndroidHead(
        path: Path,
        base: Offset,
        u: Float,
        headLit: Float,
        lookX: Float = 0f,
        lookY: Float = 0f,
        back: Boolean = false,
    ) {
        val lit = headLit.coerceIn(0f, 1f)
        val r = 0.5f * u
        if (lit > 0f) {
            drawCircle(
                Brush.radialGradient(listOf(GLOW.copy(alpha = 0.75f * lit), Color.Transparent), Offset(base.x, base.y - r * 0.4f), r * 2.1f),
                radius = r * 2.1f, center = Offset(base.x, base.y - r * 0.4f),
            )
        }
        val headColor = lerp(HEAD_OFF, HEAD_ON, lit)
        // antenas
        for (side in intArrayOf(-1, 1)) {
            val sx = base.x + side * r * 0.5f
            val sy = base.y - r * 0.82f
            drawLine(headColor, Offset(sx, sy), Offset(sx + side * r * 0.2f, sy - r * 0.38f), strokeWidth = u * 0.06f, cap = StrokeCap.Round)
        }
        // meia-lua
        path.reset()
        path.addArc(Rect(base.x - r, base.y - r, base.x + r, base.y + r), 180f, 180f)
        path.close()
        drawPath(path, headColor)
        if (!back) {
            val eyeColor = lerp(EYE_OFF, EYE_ON, lit)
            val ex = lookX * r * 0.16f
            val ey = base.y - r * 0.45f + lookY * r * 0.08f
            drawCircle(eyeColor, u * 0.06f, Offset(base.x - r * 0.45f + ex, ey))
            drawCircle(eyeColor, u * 0.06f, Offset(base.x + r * 0.45f + ex, ey))
        }
    }
}
