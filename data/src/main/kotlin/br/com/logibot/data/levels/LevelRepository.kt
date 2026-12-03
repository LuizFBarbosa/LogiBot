package br.com.logibot.data.levels

import android.content.Context
import br.com.logibot.engine.level.Chapter
import br.com.logibot.engine.level.ChapterParser
import br.com.logibot.engine.level.Level
import br.com.logibot.engine.level.LevelHash
import br.com.logibot.engine.level.LevelParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Fase carregada + hash do conteúdo (para invalidar fantasmas/progresso quando a fase muda). */
data class LevelEntry(val level: Level, val hash: String)

/** Fonte das fases (assets versionados; nunca no Room). */
interface LevelRepository {
    suspend fun levels(): List<LevelEntry>
    suspend fun level(id: String): LevelEntry?
    suspend fun chapters(): List<Chapter>
}

/**
 * Lê os JSON de `assets/levels/chN/` e de `assets/chapters/` uma única vez (cache em memória).
 * As fases já foram verificadas pelo :levelcheck no build; aqui só são carregadas.
 */
@Singleton
class AssetLevelRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : LevelRepository {

    private val mutex = Mutex()
    private var cache: List<LevelEntry>? = null
    private var chapterCache: List<Chapter>? = null

    override suspend fun levels(): List<LevelEntry> = mutex.withLock {
        cache ?: withContext(Dispatchers.IO) { loadLevels() }.also { cache = it }
    }

    override suspend fun level(id: String): LevelEntry? = levels().firstOrNull { it.level.id == id }

    override suspend fun chapters(): List<Chapter> = mutex.withLock {
        chapterCache ?: withContext(Dispatchers.IO) {
            context.assets.list(CHAPTERS).orEmpty().filter { it.endsWith(".json") }.sorted()
                .map { ChapterParser.parse(read("$CHAPTERS/$it")) }
                .sortedBy { it.number }
        }.also { chapterCache = it }
    }

    private fun loadLevels(): List<LevelEntry> {
        val out = ArrayList<LevelEntry>()
        for (dir in context.assets.list(LEVELS).orEmpty().sorted()) {
            for (file in context.assets.list("$LEVELS/$dir").orEmpty().filter { it.endsWith(".json") }.sorted()) {
                val text = read("$LEVELS/$dir/$file")
                out += LevelEntry(LevelParser.parse(text), LevelHash.of(text))
            }
        }
        return out.sortedWith(compareBy({ it.level.chapter }, { it.level.order }))
    }

    private fun read(path: String): String = context.assets.open(path).bufferedReader().use { it.readText() }

    private companion object {
        const val LEVELS = "levels"
        const val CHAPTERS = "chapters"
    }
}
