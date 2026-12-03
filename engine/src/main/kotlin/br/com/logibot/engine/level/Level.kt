package br.com.logibot.engine.level

import br.com.logibot.engine.program.CommandType
import br.com.logibot.engine.program.Concept
import br.com.logibot.engine.program.Program
import br.com.logibot.engine.world.Grid
import br.com.logibot.engine.world.World

data class LocalizedText(val pt: String, val en: String) {
    fun forLanguage(language: String): String = if (language.startsWith("en")) en else pt
}

data class Hints(val pt: List<String>, val en: List<String>) {
    fun forLanguage(language: String): List<String> = if (language.startsWith("en")) en else pt
}

enum class PredictMode(val jsonName: String) {
    SPHERE_FINAL_TILE("sphereFinalTile"),
    RECEIVERS_ACTIVE("receiversActive");

    companion object {
        fun fromJson(s: String): PredictMode? = entries.firstOrNull { it.jsonName == s }
    }
}

data class PredictConfig(val enabled: Boolean, val mode: PredictMode? = null, val target: String? = null) {
    companion object {
        val DISABLED = PredictConfig(false)
    }
}

/**
 * Objetivo (regra A.6): todos os termos listados ativos quando o mundo estabilizar.
 * Termos podem ser receptores (ativos), lâmpadas (acesas) ou tanques (cheios).
 * Com [deliverAll], cada esfera da fase também é um termo: precisa ser entregue (consumida) num receptor.
 */
data class Goal(val allActive: List<String>, val deliverAll: Boolean = false, val sphereCount: Int = 0) {
    val totalTerms: Int get() = allActive.size + if (deliverAll) sphereCount else 0

    fun satisfiedTerms(world: World): Int =
        allActive.count(world::isActive) +
            if (deliverAll) world.spheres.count { it.status == br.com.logibot.engine.world.SphereStatus.CONSUMED } else 0

    fun isSatisfied(world: World): Boolean = satisfiedTerms(world) == totalTerms
}

/** Fase carregada e validada (ver LEVEL_FORMAT.md). */
data class Level(
    val id: String,
    val chapter: Int,
    val order: Int,
    val title: LocalizedText,
    val teaches: List<String>,
    val initialWorld: World,
    val goal: Goal,
    val allowedCommands: Set<CommandType>,
    val memorySlots: Int,
    val parSlots: Int,
    val parTicks: Int,
    val energyBudget: Int,
    val predict: PredictConfig,
    val referenceSolution: Program,
    val hints: Hints,
    val story: LocalizedText?,
) {
    val grid: Grid get() = initialWorld.grid

    /** Conceitos que o portão do :levelcheck exige (regra A.9: só loop, function, conditional). */
    val gatedConcepts: Set<Concept> get() = teaches.mapNotNull(Concept::fromJson).toSet()
}
