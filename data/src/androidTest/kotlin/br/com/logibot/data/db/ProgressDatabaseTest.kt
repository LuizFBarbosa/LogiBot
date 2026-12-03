package br.com.logibot.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.logibot.data.levels.LevelEntry
import br.com.logibot.data.levels.LevelRepository
import br.com.logibot.data.progress.RoomProgressRepository
import br.com.logibot.data.progress.SolveResult
import br.com.logibot.engine.level.Chapter
import br.com.logibot.engine.level.LevelHash
import br.com.logibot.engine.level.LevelParser
import br.com.logibot.engine.program.Act
import br.com.logibot.engine.program.ActionCommand
import br.com.logibot.engine.program.Program
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgressDatabaseTest {

    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: LogiBotDatabase

    @get:Rule
    val migrations = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        LogiBotDatabase::class.java,
    )

    /** Uma fase mínima (o :data não empacota os assets do app). */
    private val levelJson = """
        {"schema":1,"id":"x-01","chapter":1,"order":1,"title":{"pt":"X","en":"X"},
         "grid":{"w":3,"h":1,"tiles":["..."]},
         "entities":[{"type":"android","x":0,"y":0,"dir":"E"},{"type":"receiver","x":2,"y":0,"id":"r1"}],
         "goal":{"allActive":["r1"]},"allowedCommands":["ANDAR"],
         "memorySlots":3,"parSlots":1,"parTicks":1,"energyBudget":30,"referenceSolution":["ANDAR"],
         "hints":{"pt":["a","b","c"],"en":["a","b","c"]}}
    """.trimIndent()

    private val levels = object : LevelRepository {
        val e = LevelEntry(LevelParser.parse(levelJson), LevelHash.of(levelJson))
        override suspend fun levels() = listOf(e)
        override suspend fun level(id: String) = e.takeIf { it.level.id == id }
        override suspend fun chapters() = emptyList<Chapter>()
    }

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ctx, LogiBotDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun upsertEConsulta() = runTest {
        val dao = db.progressDao()
        assertNull(dao.get("x-01"))
        val e = LevelProgressEntity("x-01", true, 3, 100, 1, 1, "[\"ANDAR\"]", "h", false, 0, 10L)
        dao.upsert(e)
        assertEquals(e, dao.get("x-01"))
        dao.upsert(e.copy(bestLuz = 90))
        assertEquals(1, dao.all().size)
        assertEquals(90, dao.observeAll().first().single().bestLuz)
    }

    @Test
    fun conquistaNaoSobrescreveData() = runTest {
        val dao = db.progressDao()
        assertTrue(dao.unlock(AchievementEntity("a", 1L)) > 0)
        assertEquals(-1L, dao.unlock(AchievementEntity("a", 2L)))
        assertEquals(1L, dao.observeAchievements().first().single().unlockedAt)
    }

    @Test
    fun repositorioGravaMelhorSolucaoEPerfil() = runTest {
        val repo = RoomProgressRepository(db, levels) { 42L }
        val walk = Program.of(Act(ActionCommand.ANDAR))
        val first = repo.recordSolved(SolveResult("x-01", levels.e.hash, walk, 2, 2, 85, 1))
        assertTrue(first.firstCompletion)
        assertTrue(first.newBest)
        val second = repo.recordSolved(SolveResult("x-01", levels.e.hash, walk, 1, 1, 100, 3))
        assertFalse(second.firstCompletion)
        assertTrue(second.newBest)
        val p = repo.get("x-01")!!
        assertEquals(100, p.bestLuz)
        assertEquals(walk, p.bestSolution)
        assertEquals(42L, p.completedAt)
        assertEquals(100, repo.observeProfile().first().totalLuz)
        assertEquals(100.0 / 100.0, repo.observeChapterBrilho().first()[1]!!, 1e-9)
        assertEquals(1, repo.observeProfile().first().brainLevel)
    }

    /** Base dos testes de migração: o esquema v1 exportado cria um banco válido. */
    @Test
    fun esquemaV1ExportadoEValido() {
        migrations.createDatabase("migration-test", 1).use { sqlite ->
            sqlite.execSQL(
                "INSERT INTO level_progress (levelId, completed, stars, bestLuz, bestSlots, bestTicks, bestSolutionJson, levelHash, " +
                    "predictionBonusClaimed, hintMaxUsed, completedAt) VALUES ('x-01', 1, 3, 100, 1, 1, NULL, 'h', 0, 0, 1)",
            )
        }
        // Ao criar a v2, acrescentar aqui: migrations.runMigrationsAndValidate("migration-test", 2, true, MIGRATION_1_2)
        migrations.runMigrationsAndValidate("migration-test", LogiBotDatabase.VERSION, true, *LogiBotDatabase.MIGRATIONS)
    }
}
