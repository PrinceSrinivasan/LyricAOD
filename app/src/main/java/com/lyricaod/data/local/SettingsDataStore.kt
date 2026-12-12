package com.lyricaod.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lyricaod.domain.model.AodBackgroundMode
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.AodPresentationMode
import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.LyricFont
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "lyricaod_settings")

@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val MASTER_ENABLED = booleanPreferencesKey("master_enabled")
        val USE_24_HOUR_CLOCK = booleanPreferencesKey("use_24_hour_clock")
        val SHOW_ALBUM_ART = booleanPreferencesKey("show_album_art")
        val SHOW_NOTIFICATION_ICONS = booleanPreferencesKey("show_notification_icons")
        val LYRICS_FONT_SIZE_SP = floatPreferencesKey("lyrics_font_size_sp")
        val AOD_BRIGHTNESS = floatPreferencesKey("aod_brightness")
        val PAUSE_TIMEOUT_SECONDS = intPreferencesKey("pause_timeout_seconds")
        val BURN_IN_PROTECTION_ENABLED = booleanPreferencesKey("burn_in_protection_enabled")
        val BURN_IN_SHIFT_INTERVAL_SECONDS = intPreferencesKey("burn_in_shift_interval_seconds")
        val PRESENTATION_MODE = stringPreferencesKey("presentation_mode")
        val LYRIC_FONT = stringPreferencesKey("lyric_font")
        val LYRICS_UPPERCASE = booleanPreferencesKey("lyrics_uppercase")
        val BACKGROUND_MODE = stringPreferencesKey("background_mode")
        val ORIENTATION_MODE = stringPreferencesKey("orientation_mode")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val modeName = prefs[Keys.PRESENTATION_MODE]
            val presentationMode = AodPresentationMode.entries.firstOrNull { it.name == modeName }
                ?: AodPresentationMode.SMART_LOCK_SCREEN
            val fontName = prefs[Keys.LYRIC_FONT]
            val lyricFont = LyricFont.entries.firstOrNull { it.name == fontName }
                ?: LyricFont.INTER_MEDIUM
            val bgModeName = prefs[Keys.BACKGROUND_MODE]
            val backgroundMode = AodBackgroundMode.entries.firstOrNull { it.name == bgModeName }
                ?: AodBackgroundMode.STATIC_GRADIENT
            val orientationName = prefs[Keys.ORIENTATION_MODE]
            val orientationMode = AodOrientationMode.entries.firstOrNull { it.name == orientationName }
                ?: AodOrientationMode.VERTICAL

            AppSettings(
                isMasterEnabled = prefs[Keys.MASTER_ENABLED] ?: false,
                use24HourClock = prefs[Keys.USE_24_HOUR_CLOCK] ?: true,
                showAlbumArt = prefs[Keys.SHOW_ALBUM_ART] ?: true,
                showNotificationIcons = prefs[Keys.SHOW_NOTIFICATION_ICONS] ?: true,
                lyricsFontSizeSp = (prefs[Keys.LYRICS_FONT_SIZE_SP] ?: 30f).coerceIn(22f, 40f),
                aodBrightness = (prefs[Keys.AOD_BRIGHTNESS] ?: 0.25f).coerceIn(0.01f, 1.0f),
                pauseTimeoutSeconds = (prefs[Keys.PAUSE_TIMEOUT_SECONDS] ?: 6).coerceIn(3, 60),
                burnInProtectionEnabled = prefs[Keys.BURN_IN_PROTECTION_ENABLED] ?: true,
                burnInShiftIntervalSeconds = (prefs[Keys.BURN_IN_SHIFT_INTERVAL_SECONDS] ?: 60).coerceIn(15, 120),
                presentationMode = presentationMode,
                lyricFont = lyricFont,
                lyricsUppercase = prefs[Keys.LYRICS_UPPERCASE] ?: false,
                backgroundMode = backgroundMode,
                orientationMode = orientationMode
            )
        }

    suspend fun setMasterEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.MASTER_ENABLED] = enabled }
    }

    suspend fun setUse24HourClock(use24Hour: Boolean) {
        context.settingsDataStore.edit { it[Keys.USE_24_HOUR_CLOCK] = use24Hour }
    }

    suspend fun setShowAlbumArt(show: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHOW_ALBUM_ART] = show }
    }

    suspend fun setShowNotificationIcons(show: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHOW_NOTIFICATION_ICONS] = show }
    }

    suspend fun setLyricsFontSizeSp(sizeSp: Float) {
        context.settingsDataStore.edit { it[Keys.LYRICS_FONT_SIZE_SP] = sizeSp.coerceIn(22f, 40f) }
    }

    suspend fun setAodBrightness(brightness: Float) {
        context.settingsDataStore.edit { it[Keys.AOD_BRIGHTNESS] = brightness.coerceIn(0.01f, 1.0f) }
    }

    suspend fun setPauseTimeoutSeconds(seconds: Int) {
        context.settingsDataStore.edit { it[Keys.PAUSE_TIMEOUT_SECONDS] = seconds.coerceIn(3, 60) }
    }

    suspend fun setBurnInProtectionEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BURN_IN_PROTECTION_ENABLED] = enabled }
    }

    suspend fun setBurnInShiftIntervalSeconds(seconds: Int) {
        context.settingsDataStore.edit {
            it[Keys.BURN_IN_SHIFT_INTERVAL_SECONDS] = seconds.coerceIn(15, 120)
        }
    }

    suspend fun setPresentationMode(mode: AodPresentationMode) {
        context.settingsDataStore.edit { it[Keys.PRESENTATION_MODE] = mode.name }
    }

    suspend fun setLyricFont(font: LyricFont) {
        context.settingsDataStore.edit { it[Keys.LYRIC_FONT] = font.name }
    }

    suspend fun setLyricsUppercase(uppercase: Boolean) {
        context.settingsDataStore.edit { it[Keys.LYRICS_UPPERCASE] = uppercase }
    }

    suspend fun setBackgroundMode(mode: AodBackgroundMode) {
        context.settingsDataStore.edit { it[Keys.BACKGROUND_MODE] = mode.name }
    }

    suspend fun setOrientationMode(mode: AodOrientationMode) {
        context.settingsDataStore.edit { it[Keys.ORIENTATION_MODE] = mode.name }
    }
}
