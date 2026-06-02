package com.catpush.game.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GameDao {
    @Insert
    suspend fun insertScore(score: GameScoreEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSettings(settings: GameSettingsEntity)

    @Query("SELECT MAX(score) FROM game_scores")
    fun observeBestScore(): Flow<Int?>

    @Query("SELECT COUNT(*) FROM game_scores")
    fun observeGamesPlayed(): Flow<Int>

    @Query("SELECT COALESCE(SUM(miceSquashed), 0) FROM game_scores")
    fun observeMiceSquashed(): Flow<Int>

    @Query("SELECT COALESCE(SUM(fliesSquashed), 0) FROM game_scores")
    fun observeFliesSquashed(): Flow<Int>

    @Query("SELECT soundEnabled FROM game_settings WHERE id = 1")
    fun observeSoundEnabled(): Flow<Boolean?>

    @Query("SELECT durationMode FROM game_settings WHERE id = 1")
    fun observeDurationMode(): Flow<String?>
}
