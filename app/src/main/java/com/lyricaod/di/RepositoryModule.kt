package com.lyricaod.di

import com.lyricaod.data.repository.BetterLyricsProvider
import com.lyricaod.data.repository.LrclibLyricsProvider
import com.lyricaod.data.repository.LyricsPlusProvider
import com.lyricaod.data.repository.LyricsRepositoryImpl
import com.lyricaod.data.repository.MediaStateRepositoryImpl
import com.lyricaod.data.repository.SettingsRepositoryImpl
import com.lyricaod.domain.repository.LyricsProvider
import com.lyricaod.domain.repository.LyricsRepository
import com.lyricaod.domain.repository.MediaStateRepository
import com.lyricaod.domain.repository.SettingsRepository
import com.lyricaod.service.AodOverlayController
import com.lyricaod.service.AodOverlayPresenter
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindMediaStateRepository(impl: MediaStateRepositoryImpl): MediaStateRepository

    @Binds
    @Singleton
    abstract fun bindLyricsRepository(impl: LyricsRepositoryImpl): LyricsRepository

    @Binds
    @Singleton
    abstract fun bindAodOverlayPresenter(impl: AodOverlayController): AodOverlayPresenter

    companion object {
        @Provides
        @Singleton
        fun provideLyricsProviders(
            betterLyricsProvider: BetterLyricsProvider,
            lyricsPlusProvider: LyricsPlusProvider,
            lrclibProvider: LrclibLyricsProvider
        ): List<LyricsProvider> = listOf(
            betterLyricsProvider,
            lyricsPlusProvider,
            lrclibProvider
        )
    }
}
