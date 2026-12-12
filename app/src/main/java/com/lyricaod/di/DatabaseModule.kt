package com.lyricaod.di

import android.content.Context
import androidx.room.Room
import com.lyricaod.data.local.LyricsDao
import com.lyricaod.data.local.LyricsDatabase
import com.lyricaod.data.local.LyricsLruCache
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideLyricsDatabase(@ApplicationContext context: Context): LyricsDatabase {
        return Room.databaseBuilder(
            context,
            LyricsDatabase::class.java,
            "lyricaod_lyrics.db"
        ).fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    @Provides
    @Singleton
    fun provideLyricsDao(database: LyricsDatabase): LyricsDao = database.lyricsDao()

    @Provides
    @Singleton
    fun provideLyricsLruCache(): LyricsLruCache = LyricsLruCache(maxEntries = 100)
}
