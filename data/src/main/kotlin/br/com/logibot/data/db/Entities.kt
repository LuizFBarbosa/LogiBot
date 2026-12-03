package br.com.logibot.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Progresso por fase (seção 12). As fases em si NÃO ficam no Room: são assets versionados. */
@Entity(tableName = "level_progress")
data class LevelProgressEntity(
    @PrimaryKey val levelId: String,
    val completed: Boolean,
    val stars: Int,
    val bestLuz: Int,
    val bestSlots: Int,
    val bestTicks: Int,
    /** Programa da melhor solução (JSON do ProgramJson) — o fantasma é re-simulado a partir dele. */
    val bestSolutionJson: String?,
    /** Hash da fase quando a melhor solução foi gravada (invalidação do fantasma). */
    val levelHash: String,
    val predictionBonusClaimed: Boolean,
    val hintMaxUsed: Int,
    val completedAt: Long?,
)

/** Perfil único do jogador (id = 1). */
@Entity(tableName = "player_profile")
data class PlayerProfileEntity(
    @PrimaryKey val id: Int = 1,
    val totalLuz: Int,
    val brainLevel: Int,
    val fuses: Int,
    @ColumnInfo(name = "fusesUpdatedAt") val fusesUpdatedAt: Long,
    val intuitionStreak: Int,
)

@Entity(tableName = "achievements")
data class AchievementEntity(
    @PrimaryKey val id: String,
    val unlockedAt: Long,
)
