package com.lyricaod.presentation.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lyricaod.domain.model.AodBackgroundMode
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.AodPresentationMode
import com.lyricaod.domain.model.LyricFont
import com.lyricaod.presentation.theme.LyricFonts
import com.lyricaod.util.QuickSettingsTileHelper
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.cacheMessage) {
        val message = uiState.cacheMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeCacheMessage()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SettingsSectionCard(title = "Service & Presentation") {
                    SettingSwitchRow(
                        title = "Enable Lyric AOD",
                        subtitle = "Monitor Spotify, YT Music & Apple Music and activate lock-screen AOD",
                        checked = uiState.settings.isMasterEnabled,
                        onCheckedChange = viewModel::setMasterEnabled
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "AOD Presentation Mode",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                    )
                    AodPresentationMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setPresentationMode(mode) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = uiState.settings.presentationMode == mode,
                                onClick = { viewModel.setPresentationMode(mode) }
                            )
                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsSectionCard(title = "Display & Clock") {
                    SettingSwitchRow(
                        title = "24-Hour Clock Format",
                        subtitle = if (uiState.settings.use24HourClock) "HH:mm (24-hour)" else "h:mm (12-hour)",
                        checked = uiState.settings.use24HourClock,
                        onCheckedChange = viewModel::setUse24HourClock
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingSwitchRow(
                        title = "Show Album Artwork",
                        subtitle = "Display artwork inside the AOD track pill",
                        checked = uiState.settings.showAlbumArt,
                        onCheckedChange = viewModel::setShowAlbumArt
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingSwitchRow(
                        title = "Show Notification Icons",
                        subtitle = "Display up to 3 monochrome status icons under the clock",
                        checked = uiState.settings.showNotificationIcons,
                        onCheckedChange = viewModel::setShowNotificationIcons
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "AOD Layout Orientation",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                    )
                    AodOrientationMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setOrientationMode(mode) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = uiState.settings.orientationMode == mode,
                                onClick = { viewModel.setOrientationMode(mode) }
                            )
                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsSectionCard(title = "Background Style") {
                    AodBackgroundMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setBackgroundMode(mode) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = uiState.settings.backgroundMode == mode,
                                onClick = { viewModel.setBackgroundMode(mode) }
                            )
                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsSectionCard(title = "Change Font") {
                    FontPreviewCard(
                        selectedFont = uiState.settings.lyricFont,
                        fontSizeSp = uiState.settings.lyricsFontSizeSp,
                        uppercase = uiState.settings.lyricsUppercase
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LyricFont.entries.forEachIndexed { index, font ->
                        val resolved = remember(font) { LyricFonts.resolve(font) }
                        val selected = uiState.settings.lyricFont == font
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.setLyricFont(font) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { viewModel.setLyricFont(font) }
                                )
                                Text(
                                    text = font.displayName,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 16.sp,
                                    fontFamily = resolved.fontFamily,
                                    fontWeight = resolved.activeWeight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Lyric",
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontSize = 15.sp,
                                fontFamily = resolved.fontFamily,
                                fontWeight = resolved.activeWeight
                            )
                        }
                        if (index < LyricFont.entries.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }

            item {
                SettingsSectionCard(title = "Lyrics & Brightness") {
                    SettingSwitchRow(
                        title = "All Caps Lyrics",
                        subtitle = if (uiState.settings.lyricsUppercase) {
                            "ALL CAPS ENABLED"
                        } else {
                            "Display lyrics in normal case"
                        },
                        checked = uiState.settings.lyricsUppercase,
                        onCheckedChange = viewModel::setLyricsUppercase
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingSliderRow(
                        title = "Lyrics Font Size",
                        valueLabel = "${uiState.settings.lyricsFontSizeSp.roundToInt()} sp",
                        value = uiState.settings.lyricsFontSizeSp,
                        valueRange = 22f..38f,
                        onValueChange = viewModel::setLyricsFontSizeSp
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingSliderRow(
                        title = "AOD Brightness",
                        valueLabel = "${(uiState.settings.aodBrightness * 100).roundToInt()}%",
                        value = uiState.settings.aodBrightness,
                        valueRange = 0.01f..1.0f,
                        onValueChange = viewModel::setAodBrightness
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingSliderRow(
                        title = "Stop / Pause Exit Delay",
                        valueLabel = "${uiState.settings.pauseTimeoutSeconds} s",
                        value = uiState.settings.pauseTimeoutSeconds.toFloat(),
                        valueRange = 3f..30f,
                        onValueChange = { viewModel.setPauseTimeoutSeconds(it.roundToInt()) }
                    )
                }
            }

            item {
                SettingsSectionCard(title = "OLED Burn-In Protection") {
                    SettingSwitchRow(
                        title = "Burn-In Protection",
                        subtitle = "Subtle ±6 dp pixel shift across pure black canvas",
                        checked = uiState.settings.burnInProtectionEnabled,
                        onCheckedChange = viewModel::setBurnInProtectionEnabled
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingSliderRow(
                        title = "Shift Interval",
                        valueLabel = "${uiState.settings.burnInShiftIntervalSeconds} s",
                        value = uiState.settings.burnInShiftIntervalSeconds.toFloat(),
                        valueRange = 15f..120f,
                        enabled = uiState.settings.burnInProtectionEnabled,
                        onValueChange = { viewModel.setBurnInShiftIntervalSeconds(it.roundToInt()) }
                    )
                }
            }

            item {
                SettingsSectionCard(title = "Control Center Shortcut") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Text(
                                text = "Quick Settings Tile",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Start LyricAOD directly from Control Center while music plays",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                QuickSettingsTileHelper.requestAddTile(context) { message ->
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(message)
                                    }
                                }
                            }
                        ) {
                            Text("Add Tile")
                        }
                    }
                }
            }

            item {
                SettingsSectionCard(title = "Cache & System Info") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Lyrics Cache",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Clear cached lyrics responses",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = viewModel::clearLyricsCache) {
                            Text("Clear")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val installedPlayers = uiState.permissionState.installedMusicApps
                    InfoRow(
                        "Music Apps",
                        if (installedPlayers.isNotEmpty()) installedPlayers.joinToString(", ") else "None"
                    )
                    InfoRow("Notification Access", if (uiState.permissionState.hasNotificationAccess) "Granted" else "Missing")
                    InfoRow("Display Over Other Apps", if (uiState.permissionState.hasOverlayPermission) "Granted" else "Missing")
                    InfoRow("Notification Permission", if (uiState.permissionState.hasPostNotificationsPermission) "Granted" else "Missing")
                    InfoRow("Battery Exemption", if (uiState.permissionState.isIgnoringBatteryOptimizations) "Unrestricted" else "Standard")
                    InfoRow("App Version", uiState.appVersion)
                }
            }
        }
    }
}

@Composable
private fun FontPreviewCard(
    selectedFont: LyricFont,
    fontSizeSp: Float,
    uppercase: Boolean
) {
    val typography = remember(selectedFont) { LyricFonts.resolve(selectedFont) }
    val previewActiveSp = (fontSizeSp * 0.78f).coerceIn(19f, 26f).sp
    val previewAdjacentSp = (fontSizeSp * 0.48f).coerceIn(12f, 16f).sp
    val locale = LocalLocale.current.platformLocale
    val prevSample = if (uppercase) "always you".uppercase(locale) else "always you"
    val litSample = if (uppercase) "If I'm ever ".uppercase(locale) else "If I'm ever "
    val unlitSample = if (uppercase) "gonna fall".uppercase(locale) else "gonna fall"
    val nextSample = if (uppercase) {
        "in love, I know it's gon' be you".uppercase(locale)
    } else {
        "in love, I know it's gon' be you"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color.Black,
        border = BorderStroke(1.dp, Color(0xFF282830))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "PREVIEW • ${selectedFont.displayName.uppercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.50f),
                letterSpacing = 1.sp
            )
            Text(
                text = prevSample,
                color = Color.White.copy(alpha = 0.28f),
                fontSize = previewAdjacentSp,
                fontFamily = typography.fontFamily,
                fontWeight = typography.adjacentWeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = Color.White,
                            fontWeight = typography.activeWeight,
                            shadow = Shadow(
                                color = Color.White.copy(alpha = 0.80f),
                                blurRadius = 24f
                            )
                        )
                    ) {
                        append(litSample)
                    }
                    withStyle(
                        SpanStyle(
                            color = Color.White.copy(alpha = 0.38f),
                            fontWeight = typography.activeWeight,
                            shadow = Shadow(
                                color = Color.White.copy(alpha = 0.20f),
                                blurRadius = 12f
                            )
                        )
                    ) {
                        append(unlitSample)
                    }
                },
                fontSize = previewActiveSp,
                lineHeight = (previewActiveSp.value * 1.2f).sp,
                fontFamily = typography.fontFamily,
                fontWeight = typography.activeWeight
            )
            Text(
                text = nextSample,
                color = Color.White.copy(alpha = 0.34f),
                fontSize = previewAdjacentSp,
                fontFamily = typography.fontFamily,
                fontWeight = typography.adjacentWeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    enabled: Boolean = true
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else Color.Gray
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val sliderState = rememberSliderState(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            trackRange = valueRange
        )
        LaunchedEffect(value) {
            val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
            if (sliderState.value != clamped) {
                sliderState.value = clamped
            }
        }
        Slider(
            state = sliderState,
            enabled = enabled,
            onValueChange = { newValue ->
                sliderState.value = newValue
                onValueChange(newValue)
            }
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
