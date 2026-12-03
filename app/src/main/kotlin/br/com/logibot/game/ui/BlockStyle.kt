package br.com.logibot.game.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import br.com.logibot.R
import br.com.logibot.editor.NewBlock
import br.com.logibot.editor.Node
import br.com.logibot.editor.NodeKind
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.Condition

/**
 * Cada tipo de comando tem uma cor fixa (no editor e na paleta), com texto branco:
 * andar = verde, girar = azul, pegar/soltar = laranja, acionar = âmbar, repetir = roxo,
 * decisão = rosa, função = índigo. O ícone e o texto continuam lá: nunca só a cor.
 */
enum class BlockCategory(val color: Color) {
    MOVE(Color(0xFF178A4C)),
    TURN(Color(0xFF2563D9)),
    HAND(Color(0xFFC25A0C)),
    MACHINE(Color(0xFF8F6500)),
    LOOP(Color(0xFF7442D6)),
    DECISION(Color(0xFFC2336F)),
    FUNCTION(Color(0xFF3949AB)),
}

fun ActionCommand.category(): BlockCategory = when (this) {
    ActionCommand.ANDAR -> BlockCategory.MOVE
    ActionCommand.GIRAR_ESQ, ActionCommand.GIRAR_DIR -> BlockCategory.TURN
    ActionCommand.PEGAR, ActionCommand.SOLTAR -> BlockCategory.HAND
    ActionCommand.ACIONAR -> BlockCategory.MACHINE
}

fun Node.category(): BlockCategory = when (kind) {
    NodeKind.ACTION -> action!!.category()
    NodeKind.REPEAT, NodeKind.REPEAT_UNTIL -> BlockCategory.LOOP
    NodeKind.IF -> BlockCategory.DECISION
    NodeKind.CALL -> BlockCategory.FUNCTION
}

fun NewBlock.category(): BlockCategory = when (this) {
    is NewBlock.Action -> command.category()
    NewBlock.RepeatN, is NewBlock.RepeatUntilCond -> BlockCategory.LOOP
    is NewBlock.IfCond -> BlockCategory.DECISION
    is NewBlock.CallFn -> BlockCategory.FUNCTION
}

/** Nome do sensor em palavras simples. */
@StringRes
fun Condition.labelRes(): Int = when (this) {
    Condition.ESFERA_A_FRENTE -> R.string.cond_esfera_a_frente
    Condition.CAMINHO_LIVRE -> R.string.cond_caminho_livre
    Condition.CANO_CHEIO -> R.string.cond_cano_cheio
    Condition.COR_AZUL -> R.string.cond_cor_azul
    Condition.COR_VERMELHO -> R.string.cond_cor_vermelho
    Condition.COR_VERDE -> R.string.cond_cor_verde
    Condition.PILHA_VAZIA -> R.string.cond_pilha_vazia
}
