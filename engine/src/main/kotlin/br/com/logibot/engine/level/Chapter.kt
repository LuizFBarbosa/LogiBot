package br.com.logibot.engine.level

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Módulo da cabeça que evolui em cada capítulo (seção 9). */
enum class BrainModule(val jsonName: String) {
    BULB("bulb"), EYES("eyes"), ANTENNA("antenna"), MEMORY("memory"), EMPATHY("empathy");

    companion object {
        fun fromJson(s: String): BrainModule? = entries.firstOrNull { it.jsonName == s }
    }
}

/** Visão mínima do progresso do jogador, para avaliar desbloqueios sem depender do :data. */
interface ProgressView {
    fun isLevelCompleted(levelId: String): Boolean
    fun chapterBrilho(chapter: Int): Double
}

sealed interface UnlockRule {
    fun isUnlocked(progress: ProgressView): Boolean

    data class LevelCompleted(val levelId: String) : UnlockRule {
        override fun isUnlocked(progress: ProgressView): Boolean = progress.isLevelCompleted(levelId)
    }

    /** Brilho do capítulo >= [min] (0..1). Tolerância para erro de ponto flutuante. */
    data class ChapterBrilho(val chapter: Int, val min: Double) : UnlockRule {
        override fun isUnlocked(progress: ProgressView): Boolean = progress.chapterBrilho(chapter) >= min - 1e-9
    }
}

data class Terminal(val id: String, val unlock: UnlockRule, val text: LocalizedText)

data class Chapter(
    val number: Int,
    val title: LocalizedText,
    val brainModule: BrainModule,
    val terminals: List<Terminal>,
) {
    fun unlockedTerminals(progress: ProgressView): List<Terminal> = terminals.filter { it.unlock.isUnlocked(progress) }
}

@Serializable
internal class UnlockDto(val type: String, val levelId: String? = null, val min: Double? = null, val chapter: Int? = null)

@Serializable
internal class TerminalDto(val id: String, val unlock: UnlockDto, val text: TextDto)

@Serializable
internal class ChapterDto(val chapter: Int, val title: TextDto, val brainModule: String, val terminals: List<TerminalDto> = emptyList())

/** Carrega assets/chapters/chN.json. */
object ChapterParser {
    private val json = Json { ignoreUnknownKeys = false }

    fun parse(text: String): Chapter {
        val dto = try {
            json.decodeFromString(ChapterDto.serializer(), text)
        } catch (e: SerializationException) {
            throw LevelFormatException("capítulo", listOf("JSON inválido: ${e.message}"))
        } catch (e: IllegalArgumentException) {
            throw LevelFormatException("capítulo", listOf("JSON inválido: ${e.message}"))
        }
        val errors = mutableListOf<String>()
        val module = BrainModule.fromJson(dto.brainModule)
        if (module == null) errors += "brainModule '${dto.brainModule}' inválido"
        val ids = HashSet<String>()
        val terminals = dto.terminals.mapNotNull { t ->
            if (!ids.add(t.id)) errors += "terminal '${t.id}' repetido"
            val rule: UnlockRule? = when (t.unlock.type) {
                "levelCompleted" -> t.unlock.levelId?.let { UnlockRule.LevelCompleted(it) }
                    ?: run { errors += "terminal ${t.id}: levelCompleted precisa de levelId"; null }
                "chapterBrilho" -> {
                    val min = t.unlock.min
                    if (min == null || min !in 0.0..1.0) { errors += "terminal ${t.id}: chapterBrilho precisa de min em 0..1"; null }
                    else UnlockRule.ChapterBrilho(t.unlock.chapter ?: dto.chapter, min)
                }
                else -> { errors += "terminal ${t.id}: unlock.type '${t.unlock.type}' desconhecido"; null }
            }
            rule?.let { Terminal(t.id, it, LocalizedText(t.text.pt, t.text.en)) }
        }
        if (errors.isNotEmpty() || module == null) throw LevelFormatException("capítulo ${dto.chapter}", errors)
        return Chapter(dto.chapter, LocalizedText(dto.title.pt, dto.title.en), module, terminals)
    }
}
