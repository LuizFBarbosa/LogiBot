package br.com.logibot.levelcheck

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Uma linha de `levels.lock.json`: identidade da fase + par aprovado (usado pelo app e pelo replay). */
@Serializable
data class LockEntry(val id: String, val hash: String, val parSlots: Int, val parTicks: Int)

/**
 * `app/src/main/assets/levels.lock.json`. Gerado por `:levelcheck:updateLevelsLock` e conferido
 * por `:levelcheck:verifyLevels`. Grava o par DECLARADO (aprovado); divergências do solver
 * aparecem só no relatório até serem aprovadas (regra A.10).
 */
@Serializable
data class LevelLock(val schema: Int = 1, val levels: List<LockEntry>) {

    fun toJson(): String = json.encodeToString(serializer(), this) + "\n"

    /** Diferenças legíveis em relação a [other] (vazia = iguais). */
    fun diff(other: LevelLock): List<String> {
        val a = levels.associateBy { it.id }
        val b = other.levels.associateBy { it.id }
        val out = mutableListOf<String>()
        for (id in (a.keys + b.keys).sorted()) {
            val x = a[id]; val y = b[id]
            when {
                x == null -> out += "$id: só no lock gravado"
                y == null -> out += "$id: ausente no lock gravado"
                x != y -> out += "$id: gravado=$y, atual=$x"
            }
        }
        return out
    }

    companion object {
        private val json = Json { prettyPrint = true; encodeDefaults = true }
        fun parse(text: String): LevelLock = json.decodeFromString(serializer(), text)
    }
}
