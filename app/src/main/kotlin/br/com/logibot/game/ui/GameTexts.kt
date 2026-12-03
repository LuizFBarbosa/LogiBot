package br.com.logibot.game.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import br.com.logibot.R
import br.com.logibot.data.settings.PlaybackSpeed
import br.com.logibot.engine.Direction
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.Block
import br.com.logibot.engine.program.Call
import br.com.logibot.engine.program.IfElse
import br.com.logibot.engine.program.Repeat
import br.com.logibot.engine.program.RepeatUntil
import br.com.logibot.engine.sim.FailureReason
import br.com.logibot.engine.world.World

@StringRes
fun ActionCommand.labelRes(): Int = when (this) {
    ActionCommand.ANDAR -> R.string.cmd_andar
    ActionCommand.GIRAR_ESQ -> R.string.cmd_girar_esq
    ActionCommand.GIRAR_DIR -> R.string.cmd_girar_dir
    ActionCommand.PEGAR -> R.string.cmd_pegar
    ActionCommand.SOLTAR -> R.string.cmd_soltar
    ActionCommand.ACIONAR -> R.string.cmd_acionar
}

@StringRes
fun Direction.labelRes(): Int = when (this) {
    Direction.N -> R.string.dir_n
    Direction.E -> R.string.dir_e
    Direction.S -> R.string.dir_s
    Direction.W -> R.string.dir_w
}

@StringRes
fun FailureReason.messageRes(): Int = when (this) {
    FailureReason.PAREDE -> R.string.fail_parede
    FailureReason.VAZIO -> R.string.fail_vazio
    FailureReason.BLOQUEADO -> R.string.fail_bloqueado
    FailureReason.NADA_PARA_PEGAR -> R.string.fail_nada_para_pegar
    FailureReason.NADA_PARA_SOLTAR -> R.string.fail_nada_para_soltar
    FailureReason.NADA_PARA_ACIONAR -> R.string.fail_nada_para_acionar
    FailureReason.MAO_CHEIA -> R.string.fail_mao_cheia
    FailureReason.COR_ERRADA -> R.string.fail_cor_errada
    FailureReason.MEMORIA_ESTOURADA -> R.string.fail_memoria
    FailureReason.BATERIA_ESGOTADA -> R.string.fail_bateria
    FailureReason.OBJETIVO_NAO_ATINGIDO -> R.string.fail_objetivo
}

@StringRes
fun PlaybackSpeed.labelRes(): Int = when (this) {
    PlaybackSpeed.X0_5 -> R.string.speed_0_5
    PlaybackSpeed.X1 -> R.string.speed_1
    PlaybackSpeed.X2 -> R.string.speed_2
    PlaybackSpeed.X4 -> R.string.speed_4
}

/** Nome falado de um bloco (TalkBack). */
@Composable
fun blockLabel(b: Block): String = when (b) {
    is Act -> stringResource(b.command.labelRes())
    is Repeat -> stringResource(R.string.cmd_repetir, b.times)
    is RepeatUntil -> stringResource(R.string.cmd_repetir_ate, b.condition.name)
    is IfElse -> stringResource(R.string.cmd_se, b.condition.name)
    is Call -> stringResource(R.string.cmd_call, b.function)
}

/** Resumo do tabuleiro para o leitor de tela. */
@Composable
fun boardDescription(world: World): String {
    val r = world.robots.firstOrNull() ?: return ""
    val robot = stringResource(R.string.board_robot, r.pos.y + 1, r.pos.x + 1, stringResource(r.dir.labelRes())) +
        (if (r.carrying != null) stringResource(R.string.board_carrying) else "")
    val active = world.receivers.count { it.active }
    return "$robot. " + stringResource(R.string.board_receivers, active, world.receivers.size)
}
