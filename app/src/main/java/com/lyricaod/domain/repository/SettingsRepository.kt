package com.lyricaod.domain.repository

import com.lyricaod.domain.model.AodBackgroundMode
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.AodPresentationMode
import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.LyricFont
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settingsFlow: Flow<AppSettings>

    suspend fun setMasterEnabled(enabled: Boolean)
    suspend fun setUse24HourClock(use24Hour: Boolean)
    suspend fun setShowAlbumArt(show: Boolean)
    suspend fun setShowNotificationIcons(show: Boolean)
    suspend fun setLyricsFontSizeSp(sizeSp: Float)
    suspend fun setAodBrightness(brightness: Float)
    suspend fun setPauseTimeoutSeconds(seconds: Int)
    suspend fun setBurnInProtectionEnabled(enabled: Boolean)
    suspend fun setBurnInShiftIntervalSeconds(seconds: Int)
    suspend fun setPresentationMode(mode: AodPresentationMode)
    suspend fun setLyricFont(font: LyricFont)
    suspend fun setLyricsUppercase(uppercase: Boolean)
    suspend fun setBackgroundMode(mode: AodBackgroundMode)
    suspend fun setOrientationMode(mode: AodOrientationMode)
}
