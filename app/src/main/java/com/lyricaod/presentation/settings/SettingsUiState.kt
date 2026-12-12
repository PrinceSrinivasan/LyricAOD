package com.lyricaod.presentation.settings

import com.lyricaod.BuildConfig
import com.lyricaod.domain.model.AppSettings
import com.lyricaod.domain.model.PermissionState

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val permissionState: PermissionState = PermissionState(),
    val appVersion: String = BuildConfig.VERSION_NAME,
    val cacheMessage: String? = null
)
