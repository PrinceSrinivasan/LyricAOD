package com.lyricaod.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lyricaod.data.repository.MediaStateRepositoryImpl
import com.lyricaod.domain.model.AodBackgroundMode
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.AodPresentationMode
import com.lyricaod.domain.model.LyricFont
import com.lyricaod.domain.repository.LyricsRepository
import com.lyricaod.domain.repository.SettingsRepository
import com.lyricaod.util.PermissionChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val lyricsRepository: LyricsRepository,
    private val mediaStateRepositoryImpl: MediaStateRepositoryImpl,
    private val permissionChecker: PermissionChecker
) : ViewModel() {

    private val _permissionState = MutableStateFlow(
        permissionChecker.getPermissionState(mediaStateRepositoryImpl.listenerConnected.value)
    )
    private val _cacheMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        _permissionState,
        _cacheMessage
    ) { settings, permissions, cacheMsg ->
        SettingsUiState(
            settings = settings,
            permissionState = permissions,
            cacheMessage = cacheMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState(permissionState = _permissionState.value)
    )

    fun refreshPermissions() {
        _permissionState.value = permissionChecker.getPermissionState(
            mediaStateRepositoryImpl.listenerConnected.value
        )
    }

    fun setMasterEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setMasterEnabled(enabled) }
    }

    fun setUse24HourClock(use24Hour: Boolean) {
        viewModelScope.launch { settingsRepository.setUse24HourClock(use24Hour) }
    }

    fun setShowAlbumArt(show: Boolean) {
        viewModelScope.launch { settingsRepository.setShowAlbumArt(show) }
    }

    fun setShowNotificationIcons(show: Boolean) {
        viewModelScope.launch { settingsRepository.setShowNotificationIcons(show) }
    }

    fun setLyricsFontSizeSp(sizeSp: Float) {
        viewModelScope.launch { settingsRepository.setLyricsFontSizeSp(sizeSp) }
    }

    fun setAodBrightness(brightness: Float) {
        viewModelScope.launch { settingsRepository.setAodBrightness(brightness) }
    }

    fun setPauseTimeoutSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepository.setPauseTimeoutSeconds(seconds) }
    }

    fun setBurnInProtectionEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setBurnInProtectionEnabled(enabled) }
    }

    fun setBurnInShiftIntervalSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepository.setBurnInShiftIntervalSeconds(seconds) }
    }

    fun setPresentationMode(mode: AodPresentationMode) {
        viewModelScope.launch { settingsRepository.setPresentationMode(mode) }
    }

    fun setLyricFont(font: LyricFont) {
        viewModelScope.launch { settingsRepository.setLyricFont(font) }
    }

    fun setLyricsUppercase(uppercase: Boolean) {
        viewModelScope.launch { settingsRepository.setLyricsUppercase(uppercase) }
    }

    fun setBackgroundMode(mode: AodBackgroundMode) {
        viewModelScope.launch { settingsRepository.setBackgroundMode(mode) }
    }

    fun setOrientationMode(mode: AodOrientationMode) {
        viewModelScope.launch { settingsRepository.setOrientationMode(mode) }
    }

    fun clearLyricsCache() {
        viewModelScope.launch {
            lyricsRepository.clearCache()
            _cacheMessage.value = "Lyrics cache cleared"
        }
    }

    fun consumeCacheMessage() {
        _cacheMessage.value = null
    }
}
