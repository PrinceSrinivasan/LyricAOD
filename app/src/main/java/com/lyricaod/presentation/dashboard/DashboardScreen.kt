package com.lyricaod.presentation.dashboard

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lyricaod.R
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.ServiceStatusLevel
import com.lyricaod.presentation.components.PermissionCard
import com.lyricaod.presentation.components.PlaybackCard
import com.lyricaod.presentation.components.StatusIndicatorRow
import com.lyricaod.util.AlbumArtColorExtractor
import com.lyricaod.util.AppLogger
import com.lyricaod.util.QuickSettingsTileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DashboardScreen(
    onOpenSettings: () -> Unit,
    onPreviewAod: () -> Unit,
    onOpenLiveAod: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun launchExternalIntent(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            AppLogger.w("DashboardScreen", "Unable to launch settings intent", e)
        }
    }

    var accentArgb by remember { mutableIntStateOf(AlbumArtColorExtractor.DEFAULT_MUTED_ACCENT_ARGB) }
    LaunchedEffect(uiState.playbackState.albumArt) {
        val art = uiState.playbackState.albumArt
        accentArgb = if (art == null) {
            AlbumArtColorExtractor.DEFAULT_MUTED_ACCENT_ARGB
        } else {
            withContext(Dispatchers.Default) { AlbumArtColorExtractor.extractAccentArgb(art) }
        }
    }
    val ambientGlow by animateColorAsState(
        targetValue = Color(accentArgb),
        animationSpec = tween(durationMillis = 800),
        label = "dashboard_ambient_glow"
    )

    Scaffold(
        containerColor = Color.Black,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to ambientGlow.copy(alpha = 0.28f),
                            0.28f to Color(0xFF070709),
                            1.0f to Color.Black
                        )
                    )
                )
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            item {
                DashboardHeader(onOpenSettings = onOpenSettings)
            }

            item {
                MasterToggleCard(
                    enabled = uiState.settings.isMasterEnabled,
                    presentationModeLabel = uiState.settings.presentationMode.label,
                    outcomeSummary = uiState.presentationOutcome.summary,
                    onToggle = viewModel::setMasterEnabled
                )
            }

            item {
                OrientationModeCard(
                    selectedMode = uiState.settings.orientationMode,
                    onSelectMode = viewModel::setOrientationMode
                )
            }

            item {
                Button(
                    onClick = onPreviewAod,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircleOutline,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        text = "Preview AOD Screen",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (uiState.playbackState.hasTrackMetadata || uiState.playbackState.isPlaying) {
                item {
                    PlaybackCard(
                        playbackState = uiState.playbackState,
                        interpolatedPositionMs = uiState.interpolatedPositionMs,
                        onOpenAod = onOpenLiveAod,
                        onPrevious = viewModel::skipToPrevious,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onNext = viewModel::skipToNext
                    )
                }
            }

            item {
                ConnectionStatusCard(uiState = uiState)
            }

            item {
                Text(
                    text = "Permissions",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            item {
                PermissionCard(
                    title = "Notification Access",
                    description = "Required so LyricAOD can read MediaSession metadata, playback progress, and controls from Spotify, YouTube Music, and Apple Music.",
                    isGranted = uiState.permissionState.hasNotificationAccess,
                    grantedLabel = "Granted",
                    missingLabel = "Required",
                    actionLabel = if (uiState.permissionState.hasNotificationAccess) {
                        "Manage Notification Access"
                    } else {
                        "Grant Notification Access"
                    },
                    onActionClick = { launchExternalIntent(viewModel.notificationAccessIntent()) }
                )
            }

            item {
                PermissionCard(
                    title = "Display Over Other Apps",
                    description = "Recommended on Android 14/15 so LyricAOD can display an AOD overlay window and wake into the lock screen automatically when music plays.",
                    isGranted = uiState.permissionState.hasOverlayPermission,
                    grantedLabel = "Granted",
                    missingLabel = "Missing",
                    actionLabel = if (uiState.permissionState.hasOverlayPermission) {
                        "Manage Overlay Access"
                    } else {
                        "Allow Display Over Other Apps"
                    },
                    onActionClick = { launchExternalIntent(viewModel.overlayPermissionIntent()) }
                )
            }

            if (uiState.permissionState.isPostNotificationsRequired) {
                item {
                    PermissionCard(
                        title = "Notification Permission",
                        description = "Used on Android 13+ to show an interactive quick-launch notification when automatic lock-screen launch is blocked.",
                        isGranted = uiState.permissionState.hasPostNotificationsPermission,
                        grantedLabel = "Granted",
                        missingLabel = "Missing",
                        actionLabel = if (uiState.permissionState.hasPostNotificationsPermission) {
                            "App Notification Settings"
                        } else {
                            "Allow Notifications"
                        },
                        onActionClick = {
                            if (uiState.permissionState.hasPostNotificationsPermission) {
                                launchExternalIntent(viewModel.appNotificationSettingsIntent())
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    )
                }
            }

            item {
                PermissionCard(
                    title = "Battery Optimization",
                    description = "Optional: unrestricted background execution helps keep music session listeners responsive when the screen wakes. LyricAOD never forces disabling optimization.",
                    isGranted = uiState.permissionState.isIgnoringBatteryOptimizations,
                    grantedLabel = "Unrestricted",
                    missingLabel = "Optimized (Optional)",
                    actionLabel = "Open Battery Settings",
                    onActionClick = { launchExternalIntent(viewModel.batteryOptimizationIntent()) },
                    isOptional = true
                )
            }

            item {
                ControlCenterTileCard(
                    onAddTileClick = {
                        QuickSettingsTileHelper.requestAddTile(context) { message ->
                            coroutineScope.launch { snackbarHostState.showSnackbar(message) }
                        }
                    }
                )
            }

            item {
                PlatformCapabilitiesCard(
                    onOpenAppSettings = { launchExternalIntent(viewModel.appDetailsSettingsIntent()) }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
        }
    }
}

@Composable
private fun DashboardHeader(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(R.string.app_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onOpenSettings) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Settings",
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
private fun MasterToggleCard(
    enabled: Boolean,
    presentationModeLabel: String,
    outcomeSummary: String,
    onToggle: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) {
                Color(0xFF1DB954).copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outline
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Enable Lyric AOD",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (enabled) {
                        "$presentationModeLabel • $outcomeSummary"
                    } else {
                        "Monitoring paused • Cached lyrics preserved"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = Color(0xFF1DB954)
                )
            )
        }
    }
}

@Composable
private fun OrientationModeCard(
    selectedMode: AodOrientationMode,
    onSelectMode: (AodOrientationMode) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "AOD Layout Orientation",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Choose Vertical or Horizontal (landscape) screen mode",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OrientationOptionChip(
                    label = AodOrientationMode.VERTICAL.label,
                    icon = Icons.Rounded.StayCurrentPortrait,
                    selected = selectedMode == AodOrientationMode.VERTICAL,
                    onClick = { onSelectMode(AodOrientationMode.VERTICAL) },
                    modifier = Modifier.weight(1f)
                )
                OrientationOptionChip(
                    label = AodOrientationMode.HORIZONTAL.label,
                    icon = Icons.Rounded.StayCurrentLandscape,
                    selected = selectedMode == AodOrientationMode.HORIZONTAL,
                    onClick = { onSelectMode(AodOrientationMode.HORIZONTAL) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun OrientationOptionChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeGreen = Color(0xFF1DB954)
    Surface(
        modifier = modifier.clip(RoundedCornerShape(12.dp)),
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            activeGreen.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                activeGreen.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) activeGreen else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ConnectionStatusCard(uiState: DashboardUiState) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Connection Status",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            val playerStatusText = when {
                uiState.connectionStatus.activePlayerName.isNotBlank() &&
                    uiState.connectionStatus.mediaSessionAvailable -> {
                    "${uiState.connectionStatus.activePlayerName} active"
                }
                uiState.connectionStatus.detectedMusicApps.isNotEmpty() -> {
                    uiState.connectionStatus.detectedMusicApps.joinToString(", ")
                }
                uiState.connectionStatus.spotifyDetected -> "Detected"
                else -> "Not detected"
            }
            StatusIndicatorRow(
                label = "Music Players",
                statusText = playerStatusText,
                level = if (uiState.connectionStatus.spotifyDetected ||
                    uiState.connectionStatus.mediaSessionAvailable
                ) {
                    ServiceStatusLevel.CONNECTED
                } else {
                    ServiceStatusLevel.DISCONNECTED
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StatusIndicatorRow(
                label = "Notification Access",
                statusText = if (uiState.connectionStatus.notificationAccessGranted) "Granted" else "Missing",
                level = if (uiState.connectionStatus.notificationAccessGranted) {
                    ServiceStatusLevel.CONNECTED
                } else {
                    ServiceStatusLevel.WARNING
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StatusIndicatorRow(
                label = "MediaSession",
                statusText = if (uiState.connectionStatus.mediaSessionAvailable) "Available" else "Unavailable",
                level = if (uiState.connectionStatus.mediaSessionAvailable) {
                    ServiceStatusLevel.CONNECTED
                } else {
                    ServiceStatusLevel.DISCONNECTED
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StatusIndicatorRow(
                label = "Lyrics Engine",
                statusText = uiState.connectionStatus.lyricsStatusMessage,
                level = if (uiState.connectionStatus.lyricsServiceConnected) {
                    ServiceStatusLevel.CONNECTED
                } else {
                    ServiceStatusLevel.DISCONNECTED
                }
            )
        }
    }
}

@Composable
private fun PlatformCapabilitiesCard(
    onOpenAppSettings: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Auto Lock-Screen & OEM Permissions",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "On Android 14/15 and Vivo/Xiaomi/OPPO devices, automatic lock-screen AOD launch after turning the screen off uses Display Over Other Apps (and on OEM skins may also need Autostart and Background Pop-up in App Info). When blocked, LyricAOD provides an interactive AOD notification.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onOpenAppSettings,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Open App Info & Lock-Screen Permissions")
            }
        }
    }
}

@Composable
private fun ControlCenterTileCard(
    onAddTileClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Control Center Quick Settings Tile",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Add the LyricAOD tile to your Control Center to start synchronized lyrics with one tap whenever music is playing.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onAddTileClick,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Add to Control Center")
            }
        }
    }
}
