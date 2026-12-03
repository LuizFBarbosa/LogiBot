package br.com.logibot.engine.metrics

import kotlin.math.max

enum class MemoryZone {
    /** slots <= par: ícone ✓ (círculo). */
    OPTIMAL,
    /** par < slots <= memorySlots: ícone ⚠ (triângulo), pisca devagar. */
    ABOVE_PAR,
    /** slots > memorySlots: não permite adicionar bloco. */
    BLOCKED,
}

/** Melhor Luz de uma fase e a Luz máxima possível dela (100, ou 110 com Prever). */
data class LevelLuz(val bestLuz: Int, val maxLuz: Int)

/**
 * Fórmulas do Cérebro de Luz (seção 9). Nada decorativo: tudo vem daqui e é testado.
 *
 * Regra A.7: `parTicks` é o número de ticks do programa de MENOS slots (desempate: menos ticks).
 * Por isso S = 1 e T = 1 são sempre alcançáveis juntos (Luz 100 / ⭐3).
 */
object BrainMetrics {
    const val EVOLUTION_THRESHOLD = 0.60
    const val PREDICT_BONUS = 10
    const val BASE_MAX_LUZ = 100

    fun defaultEnergyBudget(parTicks: Int): Int = max(30, 4 * parTicks)

    // ---- Indicadores ao vivo ----

    fun memoryFraction(slotsUsed: Int, memorySlots: Int): Double =
        if (memorySlots <= 0) 1.0 else slotsUsed.toDouble() / memorySlots

    fun memoryZone(slotsUsed: Int, parSlots: Int, memorySlots: Int): MemoryZone = when {
        slotsUsed > memorySlots -> MemoryZone.BLOCKED
        slotsUsed <= parSlots -> MemoryZone.OPTIMAL
        else -> MemoryZone.ABOVE_PAR
    }

    /** Bateria = 1 − ticksUsados / energyBudget, limitada a 0..1. */
    fun battery(ticksUsed: Int, energyBudget: Int): Double =
        (1.0 - ticksUsed.toDouble() / energyBudget).coerceIn(0.0, 1.0)

    /** Brilho = termos satisfeitos / total de termos do objetivo. */
    fun brilho(satisfiedTerms: Int, totalTerms: Int): Double =
        if (totalTerms <= 0) 0.0 else satisfiedTerms.toDouble() / totalTerms

    // ---- Pontuação persistente ----

    /** S = min(1, parSlots / slotsUsados). */
    fun slotScore(parSlots: Int, slotsUsed: Int): Double = minOf(1.0, parSlots.toDouble() / slotsUsed)

    /** T = min(1, parTicks / ticksUsados). */
    fun tickScore(parTicks: Int, ticksUsed: Int): Double = minOf(1.0, parTicks.toDouble() / ticksUsed)

    /**
     * Luz = round(100 × (0.5 + 0.3·S + 0.2·T)), de 50 a 100. Calculada em aritmética inteira
     * exata (arredonda .5 para cima) para não depender de erro de ponto flutuante.
     */
    fun luz(parSlots: Int, parTicks: Int, slotsUsed: Int, ticksUsed: Int): Int {
        require(slotsUsed > 0 && ticksUsed > 0) { "slots e ticks usados devem ser > 0" }
        val (sn, sd) = if (slotsUsed <= parSlots) 1L to 1L else parSlots.toLong() to slotsUsed.toLong()
        val (tn, td) = if (ticksUsed <= parTicks) 1L to 1L else parTicks.toLong() to ticksUsed.toLong()
        val d = sd * td
        val n = 50 * d + 30 * sn * td + 20 * tn * sd
        return ((2 * n + d) / (2 * d)).toInt()
    }

    /** Luz com bônus do Prever (+10 uma única vez por fase, se acertou). */
    fun luzWithBonus(baseLuz: Int, predictionCorrectAndUnclaimed: Boolean): Int =
        baseLuz + if (predictionCorrectAndUnclaimed) PREDICT_BONUS else 0

    fun maxLuz(predictEnabled: Boolean): Int = BASE_MAX_LUZ + if (predictEnabled) PREDICT_BONUS else 0

    /** ⭐1 resolver; ⭐2 se S = 1; ⭐3 se S = 1 e T = 1. */
    fun stars(parSlots: Int, parTicks: Int, slotsUsed: Int, ticksUsed: Int): Int = when {
        slotsUsed > parSlots -> 1
        ticksUsed > parTicks -> 2
        else -> 3
    }

    /** Brilho do capítulo = Σ melhor Luz / Σ Luz máxima (fases não resolvidas contam 0). */
    fun chapterBrilho(levels: List<LevelLuz>): Double {
        val max = levels.sumOf { it.maxLuz }
        return if (max == 0) 0.0 else levels.sumOf { it.bestLuz }.toDouble() / max
    }

    /** O módulo da cabeça evolui (animação + terminal) com Brilho do capítulo >= 0,60. */
    fun moduleEvolved(chapterBrilho: Double): Boolean = chapterBrilho >= EVOLUTION_THRESHOLD - 1e-9
}
