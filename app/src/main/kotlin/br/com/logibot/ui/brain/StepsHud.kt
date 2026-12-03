package br.com.logibot.ui.brain

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.logibot.R
import br.com.logibot.game.board.AndroidBotArt
import br.com.logibot.game.board.AndroidBotArt.drawAndroidHead
import br.com.logibot.game.board.NightBoardColors

/**
 * Painel de cima do jogo: a cabeça do Android (acende só quando o objetivo é cumprido) e três
 * contadores com palavras simples: Comandos usados / limite (meta ⭐), Passos (meta) e Objetivo.
 */
@Composable
fun StepsHud(
    commandsUsed: Int,
    commandsMax: Int,
    commandsTarget: Int,
    steps: Int?,
    stepsTarget: Int,
    stepsPlanned: Boolean,
    goalDone: Int,
    goalTotal: Int,
    headLit: Float,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Row(modifier.testTag("hud"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val headCd = stringResource(if (headLit >= 0.5f) R.string.hud_head_lit else R.string.hud_head_off)
        AndroidHeadBadge(headLit, Modifier.size(52.dp).semantics { contentDescription = headCd })

        val overTarget = commandsUsed > commandsTarget
        Stat(
            label = stringResource(R.string.hud_commands),
            value = "$commandsUsed/$commandsMax",
            caption = stringResource(R.string.hud_target, commandsTarget),
            valueColor = if (overTarget) GOLD_WARN else cs.onSurface,
            cd = stringResource(R.string.hud_commands_cd, commandsUsed, commandsMax, commandsTarget),
            modifier = Modifier.weight(1f).testTag("hud-commands"),
        )
        val stepsText = when {
            steps == null -> "–"
            stepsPlanned -> "≈$steps"
            else -> steps.toString()
        }
        Stat(
            label = stringResource(R.string.hud_steps),
            value = stepsText,
            caption = stringResource(R.string.hud_target, stepsTarget),
            valueColor = if (steps != null && steps > stepsTarget && !stepsPlanned) GOLD_WARN else cs.onSurface,
            cd = stringResource(R.string.hud_steps_cd, stepsText, stepsTarget),
            modifier = Modifier.weight(1f).testTag("hud-steps"),
        )
        Stat(
            label = stringResource(R.string.hud_goal),
            value = "$goalDone/$goalTotal",
            caption = stringResource(if (goalDone >= goalTotal) R.string.hud_goal_done else R.string.hud_goal_todo),
            valueColor = if (goalDone >= goalTotal) AndroidBotArt.BODY_SHADE else cs.onSurface,
            cd = stringResource(R.string.hud_goal_cd, goalDone, goalTotal),
            modifier = Modifier.weight(1f),
        )
    }
}

private val GOLD_WARN = Color(0xFFD9822B)

@Composable
private fun Stat(label: String, value: String, caption: String, valueColor: Color, cd: String, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier
            .background(cs.surfaceVariant, RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = cd },
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 1, softWrap = false)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = valueColor)
        Text(caption, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1)
    }
}

/** Cabeça do Android sobre o fundo escuro do tabuleiro. */
@Composable
fun AndroidHeadBadge(headLit: Float, modifier: Modifier = Modifier) {
    val path = remember { Path() }
    Box(modifier.background(NightBoardColors.boardBg, RoundedCornerShape(14.dp))) {
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width * 0.62f
            drawAndroidHead(path, Offset(size.width / 2, size.height * 0.74f), u, headLit)
        }
    }
}
