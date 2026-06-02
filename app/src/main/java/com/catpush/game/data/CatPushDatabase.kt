package com.catpush.game.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [GameScoreEntity::class, GameSettingsEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class CatPushDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao

    companion object {
        @Volatile
        private var instance: CatPushDatabase? = null

        fun get(context: Context): CatPushDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CatPushDatabase::class.java,
                    "catpush.db",
                )
                    .addMigrations(Migration1To2)
                    .build()
                    .also { instance = it }
            }

        private val Migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE game_settings ADD COLUMN durationMode TEXT NOT NULL DEFAULT 'ThirtySeconds'",
                )
            }
        }
    }
}
