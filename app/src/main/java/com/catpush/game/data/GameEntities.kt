package com.catpush.game.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "game_scores")
data class GameScoreEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val score: Int,
    val miceSquashed: Int,
    val fliesSquashed: Int,
    val durationSeconds: Int,
    val playedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "game_settings")
data class GameSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val soundEnabled: Boolean = true,
    val durationMode: String = "ThirtySeconds",
)
