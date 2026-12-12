package com.lyricaod.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [LyricsCacheEntity::class],
    version = 2,
    exportSchema = true
)
abstract class LyricsDatabase : RoomDatabase() {
    abstract fun lyricsDao(): LyricsDao
}
