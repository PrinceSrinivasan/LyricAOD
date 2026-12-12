package com.lyricaod.data.repository

import com.lyricaod.data.local.SettingsDataStore
import com.lyricaod.domain.model.AodBackgroundMode
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.AodPresentationMode
import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.LyricFont
import com.lyricaod.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val settingsDataStore: SettingsDataStore
) : SettingsRepository {

    override val settingsFlow: Flow<AppSettings> = settingsDataStore.settingsFlow

    override suspend fun setMasterEnabled(enabled: Boolean) {
        settingsDataStore.setMasterEnabled(enabled)
    }

    override suspend fun setUse24HourClock(use24Hour: Boolean) {
        settingsDataStore.setUse24HourClock(use24Hour)
    }

    override suspend fun setShowAlbumArt(show: Boolean) {
        settingsDataStore.setShowAlbumArt(show)
    }

    override suspend fun setShowNotificationIcons(show: Boolean) {
        settingsDataStore.setShowNotificationIcons(show)
    }

    override suspend fun setLyricsFontSizeSp(sizeSp: Float) {
        settingsDataStore.setLyricsFontSizeSp(sizeSp)
    }

    override suspend fun setAodBrightness(brightness: Float) {
        settingsDataStore.setAodBrightness(brightness)
    }

    override suspend fun setPauseTimeoutSeconds(seconds: Int) {
        settingsDataStore.setPauseTimeoutSeconds(seconds)
    }

    override suspend fun setBurnInProtectionEnabled(enabled: Boolean) {
        settingsDataStore.setBurnInProtectionEnabled(enabled)
    }

    override suspend fun setBurnInShiftIntervalSeconds(seconds: Int) {
        settingsDataStore.setBurnInShiftIntervalSeconds(seconds)
    }

    override suspend fun setPresentationMode(mode: AodPresentationMode) {
        settingsDataStore.setPresentationMode(mode)
    }

    override suspend fun setLyricFont(font: LyricFont) {
        settingsDataStore.setLyricFont(font)
    }

    override suspend fun setLyricsUppercase(uppercase: Boolean) {
        settingsDataStore.setLyricsUppercase(uppercase)
    }

    override suspend fun setBackgroundMode(mode: AodBackgroundMode) {
        settingsDataStore.setBackgroundMode(mode)
    }

    override suspend fun setOrientationMode(mode: AodOrientationMode) {
        settingsDataStore.setOrientationMode(mode)
    }
}
