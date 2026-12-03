package br.com.logibot.engine.sim

import br.com.logibot.engine.program.BlockPath
import br.com.logibot.engine.world.World
import br.com.logibot.engine.world.WorldEvent

/** Motivos de falha (seção 3 + regras complementares). As mensagens amigáveis ficam nos strings do app. */
enum class FailureReason {
    /** Parede ou fora do grid à frente ao ANDAR. */
    PAREDE,
    /** Vazio `~` à frente (ANDAR ou SOLTAR). */
    VAZIO,
    /** "Há algo no caminho." — esfera, receptor, trilho, batente (ANDAR) ou destino ocupado (SOLTAR). */
    BLOQUEADO,
    NADA_PARA_PEGAR,
    /** SOLTAR sem carregar esfera. [Decisão: a spec não definia este caso.] */
    NADA_PARA_SOLTAR,
    /** ACIONAR sem alavanca/válvula/espelho à frente. */
    NADA_PARA_ACIONAR,
    MAO_CHEIA,
    /** SOLTAR num receptor de outra cor (Ato 3). */
    COR_ERRADA,
    /** Programa maior que memorySlots ou recursão acima da profundidade máxima. */
    MEMORIA_ESTOURADA,
    BATERIA_ESGOTADA,
    OBJETIVO_NAO_ATINGIDO,
}

enum class TimeoutKind {
    /** Mais de 1.000 ticks de programa. */
    PROGRAM_TICKS,
    /** Mais de 10.000 passos de controle seguidos sem comando de ação. */
    CONTROL_STEPS,
}

sealed interface Outcome {
    data object Solved : Outcome

    /** [tick] = último tick executado; [blockPath] = bloco responsável (null se não houver). */
    data class Failed(val reason: FailureReason, val tick: Int, val blockPath: BlockPath?) : Outcome

    /** "O Android entrou num pensamento infinito." */
    data class Timeout(val kind: TimeoutKind, val tick: Int, val blockPath: BlockPath?) : Outcome
}

/**
 * Foto imutável do mundo após um tick. [index] é a posição na linha do tempo (0 = estado inicial);
 * [programTick] = ticks de programa gastos até aqui (não avança durante o assentamento).
 */
data class Snapshot(
    val index: Int,
    val programTick: Int,
    val world: World,
    val programCounter: BlockPath?,
    val events: List<WorldEvent>,
    val settling: Boolean,
) {
    val hash: Long = world.stateHash()
}

data class Metrics(val slotsUsed: Int, val ticksUsed: Int)

data class Trace(val snapshots: List<Snapshot>, val outcome: Outcome, val metrics: Metrics) {
    val finalSnapshot: Snapshot get() = snapshots.last()

    /** Todos os eventos com o índice do snapshot em que ocorreram (marcadores do scrubber). */
    val eventLog: List<Pair<Int, WorldEvent>>
        get() = snapshots.flatMap { s -> s.events.map { s.index to it } }
}
