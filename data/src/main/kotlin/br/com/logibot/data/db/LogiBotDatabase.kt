package br.com.logibot.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProgressDao {
    @Query("SELECT * FROM level_progress")
    fun observeAll(): Flow<List<LevelProgressEntity>>

    @Query("SELECT * FROM level_progress")
    suspend fun all(): List<LevelProgressEntity>

    @Query("SELECT * FROM level_progress WHERE levelId = :levelId")
    suspend fun get(levelId: String): LevelProgressEntity?

    @Upsert
    suspend fun upsert(entity: LevelProgressEntity)

    @Query("SELECT * FROM player_profile WHERE id = 1")
    fun observeProfile(): Flow<PlayerProfileEntity?>

    @Query("SELECT * FROM player_profile WHERE id = 1")
    suspend fun profile(): PlayerProfileEntity?

    @Upsert
    suspend fun upsertProfile(entity: PlayerProfileEntity)

    @Query("SELECT * FROM achievements ORDER BY unlockedAt")
    fun observeAchievements(): Flow<List<AchievementEntity>>

    /** Conquistas são desbloqueadas uma única vez (a data original é mantida). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun unlock(entity: AchievementEntity): Long
}

/**
 * Banco de progresso. Versão 1. Toda mudança de esquema exige uma Migration com teste
 * (ver `data/src/androidTest/.../MigrationTest.kt`) e o JSON exportado em `data/schemas/`.
 */
@Database(
    entities = [LevelProgressEntity::class, PlayerProfileEntity::class, AchievementEntity::class],
    version = LogiBotDatabase.VERSION,
    exportSchema = true,
)
abstract class LogiBotDatabase : RoomDatabase() {
    abstract fun progressDao(): ProgressDao

    companion object {
        const val VERSION = 1
        const val NAME = "logibot.db"

        /** Migrações registradas (vazia na v1). */
        val MIGRATIONS = emptyArray<androidx.room.migration.Migration>()
    }
}
