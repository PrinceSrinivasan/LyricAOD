package com.lyricaod.presentation.aod

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.lyricaod.domain.model.AodBackgroundMode
import com.lyricaod.domain.model.AodOrientationMode
import com.lyricaod.domain.model.MediaPlaybackState
import com.lyricaod.domain.model.NotificationIconModel
import com.lyricaod.domain.usecase.PositionInterpolator
import com.lyricaod.domain.usecase.WordSyncEngine
import com.lyricaod.presentation.theme.LyricFonts
import com.lyricaod.util.TimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun AodScreen(
    uiState: AodUiState,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onAdjustBrightness: (Int) -> Unit = {},
    onRetryLyrics: () -> Unit,
    onExit: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings = uiState.settings

    val animatedAccentColor by animateColorAsState(
        targetValue = Color(uiState.accentColorArgb),
        animationSpec = tween(durationMillis = 900),
        label = "cover_accent_color"
    )
    val animatedSecondaryColor by animateColorAsState(
        targetValue = Color(uiState.secondaryAccentColorArgb),
        animationSpec = tween(durationMillis = 1_000),
        label = "cover_secondary_color"
    )
    val animatedTertiaryColor by animateColorAsState(
        targetValue = Color(uiState.tertiaryAccentColorArgb),
        animationSpec = tween(durationMillis = 1_100),
        label = "cover_tertiary_color"
    )

    var gradientPhaseRad by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(lifecycleOwner, settings.backgroundMode) {
        if (settings.backgroundMode != AodBackgroundMode.MOVING_GRADIENT) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastFrameMs = withFrameMillis { it }
            while (isActive) {
                withFrameMillis { nowMs ->
                    val deltaSec = ((nowMs - lastFrameMs).coerceIn(0L, 50L)) / 1000f
                    lastFrameMs = nowMs
                    gradientPhaseRad = (gradientPhaseRad + deltaSec * 0.36f) % 62.83185f
                }
            }
        }
    }

    // OLED Burn-in Protection: shifts content smoothly within ±6 dp on a lifecycle-aware interval.
    var targetShiftXDp by remember { mutableFloatStateOf(0f) }
    var targetShiftYDp by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(
        lifecycleOwner,
        settings.burnInProtectionEnabled,
        settings.burnInShiftIntervalSeconds
    ) {
        if (!settings.burnInProtectionEnabled) {
            targetShiftXDp = 0f
            targetShiftYDp = 0f
            return@LaunchedEffect
        }
        val intervalMs = settings.burnInShiftIntervalSeconds.coerceAtLeast(15) * 1_000L
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(intervalMs)
                targetShiftXDp = Random.nextFloat() * 12f - 6f
                targetShiftYDp = Random.nextFloat() * 12f - 6f
            }
        }
    }

    val animatedShiftX by animateDpAsState(
        targetValue = targetShiftXDp.dp,
        animationSpec = tween(durationMillis = 1_500),
        label = "burn_in_x"
    )
    val animatedShiftY by animateDpAsState(
        targetValue = targetShiftYDp.dp,
        animationSpec = tween(durationMillis = 1_500),
        label = "burn_in_y"
    )

    var clockText by remember(settings.use24HourClock) {
        mutableStateOf(formatClock(settings.use24HourClock))
    }
    LaunchedEffect(lifecycleOwner, settings.use24HourClock) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                clockText = formatClock(settings.use24HourClock)
                val nowMs = System.currentTimeMillis()
                val delayMs = (60_000L - (nowMs % 60_000L)).coerceAtLeast(1_000L)
                delay(delayMs)
            }
        }
    }

    val latestUiState by rememberUpdatedState(uiState)
    var framePositionMs by remember { mutableLongStateOf(uiState.displayPositionMs) }

    SideEffect {
        if (!uiState.playbackState.isPlaying) {
            framePositionMs = uiState.displayPositionMs
        }
    }

    LaunchedEffect(lifecycleOwner, uiState.playbackState.isPlaying) {
        if (!uiState.playbackState.isPlaying) return@LaunchedEffect
        framePositionMs = PositionInterpolator.computeCurrentPositionMs(
            state = latestUiState.playbackState,
            nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
        )
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                withFrameMillis {
                    val current = latestUiState
                    framePositionMs = PositionInterpolator.computeCurrentPositionMs(
                        state = current.playbackState,
                        nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
                    )
                }
            }
        }
    }

    val displayedPositionMs = if (uiState.playbackState.isPlaying) {
        framePositionMs
    } else {
        uiState.displayPositionMs
    }

    val effectiveSyncState = remember(
        displayedPositionMs,
        uiState.playbackState.isPlaying,
        uiState.activeLyrics,
        uiState.lyricsSyncState
    ) {
        val activeLyrics = uiState.activeLyrics
        if (uiState.playbackState.isPlaying && activeLyrics != null) {
            WordSyncEngine.computeSyncState(
                lyrics = activeLyrics,
                positionMs = displayedPositionMs,
                isLoading = uiState.lyricsSyncState.isLoading,
                errorMessage = uiState.lyricsSyncState.errorMessage
            )
        } else {
            uiState.lyricsSyncState
        }
    }

    val lyricsSnapshot = remember(effectiveSyncState) {
        LyricsDisplaySnapshot.from(effectiveSyncState)
    }
    val configuration = LocalConfiguration.current
    val isLandscape = settings.orientationMode == AodOrientationMode.HORIZONTAL ||
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onExit() })
            }
    ) {
        AodBackgroundLayer(
            backgroundMode = settings.backgroundMode,
            animatedAccentColor = animatedAccentColor,
            animatedSecondaryColor = animatedSecondaryColor,
            animatedTertiaryColor = animatedTertiaryColor,
            gradientPhaseRad = gradientPhaseRad
        )

        val contentModifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .offset { IntOffset(animatedShiftX.roundToPx(), animatedShiftY.roundToPx()) }

        if (isLandscape) {
            AodLandscapeContent(
                uiState = uiState,
                clockText = clockText,
                displayedPositionMs = displayedPositionMs,
                lyricsSnapshot = lyricsSnapshot,
                onTogglePlayPause = onTogglePlayPause,
                onSkipPrevious = onSkipPrevious,
                onSkipNext = onSkipNext,
                onSeek = onSeek,
                onAdjustBrightness = onAdjustBrightness,
                onRetryLyrics = onRetryLyrics,
                modifier = contentModifier
            )
        } else {
            AodPortraitContent(
                uiState = uiState,
                clockText = clockText,
                displayedPositionMs = displayedPositionMs,
                lyricsSnapshot = lyricsSnapshot,
                onTogglePlayPause = onTogglePlayPause,
                onSkipPrevious = onSkipPrevious,
                onSkipNext = onSkipNext,
                onSeek = onSeek,
                onAdjustBrightness = onAdjustBrightness,
                onRetryLyrics = onRetryLyrics,
                modifier = contentModifier
            )
        }
    }
}

@Composable
private fun AodBackgroundLayer(
    backgroundMode: AodBackgroundMode,
    animatedAccentColor: Color,
    animatedSecondaryColor: Color,
    animatedTertiaryColor: Color,
    gradientPhaseRad: Float
) {
    when (backgroundMode) {
        AodBackgroundMode.NONE -> {
            // Pure OLED black (#000000) background already set on root Box.
        }

        AodBackgroundMode.STATIC_GRADIENT -> {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxDim = max(size.width, size.height)
                drawRect(color = Color.Black)

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedAccentColor.copy(alpha = 0.44f),
                            animatedAccentColor.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.74f, size.height * 0.47f),
                        radius = maxDim * 0.62f
                    ),
                    center = Offset(size.width * 0.74f, size.height * 0.47f),
                    radius = maxDim * 0.62f
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedAccentColor.copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.34f, size.height * 0.56f),
                        radius = maxDim * 0.48f
                    ),
                    center = Offset(size.width * 0.34f, size.height * 0.56f),
                    radius = maxDim * 0.48f
                )

                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.88f),
                            0.20f to Color.Transparent,
                            0.76f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.92f)
                        )
                    )
                )
            }
        }

        AodBackgroundMode.MOVING_GRADIENT -> {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxDim = max(size.width, size.height)
                drawRect(color = Color.Black)

                val p1Center = Offset(
                    x = size.width * (0.54f + 0.32f * sin(gradientPhaseRad * 0.85f)),
                    y = size.height * (0.45f + 0.18f * cos(gradientPhaseRad * 0.62f))
                )
                val p1Radius = maxDim * (0.64f + 0.07f * sin(gradientPhaseRad * 0.7f))

                val p2Center = Offset(
                    x = size.width * (0.42f + 0.34f * cos(gradientPhaseRad * 0.71f + 1.4f)),
                    y = size.height * (0.56f + 0.20f * sin(gradientPhaseRad * 0.93f + 0.8f))
                )
                val p2Radius = maxDim * (0.58f + 0.08f * cos(gradientPhaseRad * 0.55f))

                val p3Center = Offset(
                    x = size.width * (0.50f + 0.26f * sin(gradientPhaseRad * 1.08f + 2.6f)),
                    y = size.height * (0.38f + 0.16f * cos(gradientPhaseRad * 0.77f + 2.1f))
                )
                val p3Radius = maxDim * (0.52f + 0.06f * sin(gradientPhaseRad * 0.88f + 1.2f))

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedAccentColor.copy(alpha = 0.50f),
                            animatedAccentColor.copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = p1Center,
                        radius = p1Radius
                    ),
                    center = p1Center,
                    radius = p1Radius
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedSecondaryColor.copy(alpha = 0.42f),
                            animatedSecondaryColor.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = p2Center,
                        radius = p2Radius
                    ),
                    center = p2Center,
                    radius = p2Radius
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedTertiaryColor.copy(alpha = 0.34f),
                            animatedTertiaryColor.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        center = p3Center,
                        radius = p3Radius
                    ),
                    center = p3Center,
                    radius = p3Radius
                )

                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.84f),
                            0.18f to Color.Transparent,
                            0.78f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.90f)
                        )
                    )
                )
            }
        }
    }
}

@Composable
private fun AodPortraitContent(
    uiState: AodUiState,
    clockText: String,
    displayedPositionMs: Long,
    lyricsSnapshot: LyricsDisplaySnapshot,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onAdjustBrightness: (Int) -> Unit,
    onRetryLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = uiState.settings
    val batteryStatus = rememberBatteryStatus()

    Column(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top section: Clean album art + title/artist on left, Digital clock + notification icons on right.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            TrackHeader(
                playbackState = uiState.playbackState,
                showAlbumArt = settings.showAlbumArt,
                isPreviewSample = uiState.isSamplePreviewActive,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = 240.dp)
            )

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(start = 16.dp)
            ) {
                AodClockText(
                    clockText = clockText,
                    fontSizeSp = 34f,
                    textAlign = TextAlign.End
                )

                ClockMetaBadges(
                    showNotificationIcons = settings.showNotificationIcons,
                    icons = uiState.playbackState.activeNotificationIcons,
                    batteryStatus = batteryStatus
                )
            }
        }

        // Center section: Left-aligned bold smoothly-scrolling synchronized lyrics
        LyricsPaneSection(
            uiState = uiState,
            lyricsSnapshot = lyricsSnapshot,
            onRetryLyrics = onRetryLyrics,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        // Bottom section: Apple Music-style progress row, bottom-left brightness controls, and centered playback controls
        MediaControlsSection(
            playbackState = uiState.playbackState,
            displayPositionMs = displayedPositionMs,
            brightnessPercent = (settings.aodBrightness * 100f).roundToInt().coerceIn(1, 100),
            isSamplePreview = uiState.isSamplePreviewActive,
            pauseCountdownSeconds = uiState.pauseCountdownSeconds,
            compactLandscape = false,
            onTogglePlayPause = onTogglePlayPause,
            onSkipPrevious = onSkipPrevious,
            onSkipNext = onSkipNext,
            onSeek = onSeek,
            onAdjustBrightness = onAdjustBrightness
        )
    }
}

@Composable
private fun AodLandscapeContent(
    uiState: AodUiState,
    clockText: String,
    displayedPositionMs: Long,
    lyricsSnapshot: LyricsDisplaySnapshot,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onAdjustBrightness: (Int) -> Unit,
    onRetryLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = uiState.settings
    val batteryStatus = rememberBatteryStatus()
    val consumeTapSource = remember { MutableInteractionSource() }
    val artBitmap = remember(uiState.playbackState.albumArt) {
        uiState.playbackState.albumArt?.asImageBitmap()
    }
    val (titleText, artistText) = rememberTrackLabels(
        playbackState = uiState.playbackState,
        isPreviewSample = uiState.isSamplePreviewActive
    )

    Row(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left side: Digital clock at top-left, then centered album art, song/artist underneath, player buttons, and brightness buttons below.
        BoxWithConstraints(
            modifier = Modifier
                .weight(0.41f)
                .fillMaxHeight()
        ) {
            val compact = maxHeight < 340.dp
            val artSize = (maxHeight * 0.27f).coerceIn(72.dp, 128.dp)
            val clockSizeSp = if (compact) 24f else 28f

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AodClockText(
                        clockText = clockText,
                        fontSizeSp = clockSizeSp,
                        textAlign = TextAlign.Start
                    )

                    ClockMetaBadges(
                        showNotificationIcons = settings.showNotificationIcons,
                        icons = uiState.playbackState.activeNotificationIcons,
                        batteryStatus = batteryStatus
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = consumeTapSource,
                            indication = null,
                            onClick = {}
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (settings.showAlbumArt) {
                        AlbumArtBox(
                            artBitmap = artBitmap,
                            titleText = titleText,
                            sizeDp = artSize,
                            cornerRadiusDp = 12.dp
                        )
                        Spacer(modifier = Modifier.height(if (compact) 6.dp else 8.dp))
                    }

                    Text(
                        text = titleText,
                        color = Color.White,
                        fontSize = if (compact) 14.sp else 15.sp,
                        fontFamily = LyricFonts.GoogleSansFontFamily,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = artistText,
                        color = Color.White.copy(alpha = 0.68f),
                        fontSize = if (compact) 12.sp else 13.sp,
                        fontFamily = LyricFonts.GoogleSansFontFamily,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(if (compact) 6.dp else 10.dp))

                    MediaControlsSection(
                        playbackState = uiState.playbackState,
                        displayPositionMs = displayedPositionMs,
                        brightnessPercent = (settings.aodBrightness * 100f).roundToInt().coerceIn(1, 100),
                        isSamplePreview = uiState.isSamplePreviewActive,
                        pauseCountdownSeconds = uiState.pauseCountdownSeconds,
                        compactLandscape = true,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipPrevious = onSkipPrevious,
                        onSkipNext = onSkipNext,
                        onSeek = onSeek,
                        onAdjustBrightness = onAdjustBrightness
                    )
                }
            }
        }

        // Right side: Full-height synchronized lyrics viewport.
        LyricsPaneSection(
            uiState = uiState,
            lyricsSnapshot = lyricsSnapshot,
            onRetryLyrics = onRetryLyrics,
            modifier = Modifier
                .weight(0.59f)
                .fillMaxHeight()
                .padding(start = 28.dp)
        )
    }
}

@Composable
private fun AodClockText(
    clockText: String,
    fontSizeSp: Float,
    textAlign: TextAlign
) {
    Text(
        text = clockText,
        color = Color.White,
        fontSize = fontSizeSp.sp,
        fontFamily = LyricFonts.GoogleSansFontFamily,
        fontWeight = FontWeight.Bold,
        style = TextStyle(fontFeatureSettings = "tnum"),
        textAlign = textAlign
    )
}

@Composable
private fun ClockMetaBadges(
    showNotificationIcons: Boolean,
    icons: List<NotificationIconModel>,
    batteryStatus: BatteryStatus
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showNotificationIcons && icons.isNotEmpty()) {
            NotificationIconsRow(icons = icons)
        }
        if (batteryStatus.levelPercent in 0..100) {
            BatteryStatusBadge(
                levelPercent = batteryStatus.levelPercent,
                isCharging = batteryStatus.isCharging
            )
        }
    }
}

@Composable
private fun LyricsPaneSection(
    uiState: AodUiState,
    lyricsSnapshot: LyricsDisplaySnapshot,
    onRetryLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Top,
        horizontalAlignment = Alignment.Start
    ) {
        if (uiState.isSamplePreviewActive) {
            Text(
                text = "PREVIEW MODE • SAMPLE DATA",
                color = Color.White.copy(alpha = 0.48f),
                fontSize = 11.sp,
                fontFamily = LyricFonts.GoogleSansFontFamily,
                letterSpacing = 1.4.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
            )
        }

        KaraokeLyricsDisplay(
            lines = uiState.activeLyrics?.lines.orEmpty(),
            snapshot = lyricsSnapshot,
            trackIdentity = "${uiState.playbackState.trackTitle}|${uiState.playbackState.artistName}",
            currentFontSizeSp = uiState.settings.lyricsFontSizeSp,
            lyricFont = uiState.settings.lyricFont,
            uppercase = uiState.settings.lyricsUppercase,
            onRetry = onRetryLyrics,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun rememberTrackLabels(
    playbackState: MediaPlaybackState,
    isPreviewSample: Boolean
): Pair<String, String> {
    val titleText = when {
        isPreviewSample -> playbackState.trackTitle
        playbackState.hasTrackMetadata -> playbackState.trackTitle.ifBlank { "Unknown Track" }
        else -> "No Active Music"
    }
    val artistText = when {
        isPreviewSample -> playbackState.artistName
        playbackState.hasTrackMetadata -> playbackState.artistName.ifBlank { "Unknown Artist" }
        else -> "Spotify, YT Music, Apple Music"
    }
    return titleText to artistText
}

@Composable
private fun AlbumArtBox(
    artBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    titleText: String,
    sizeDp: Dp,
    cornerRadiusDp: Dp
) {
    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(cornerRadiusDp))
            .background(Color(0xFF18181C)),
        contentAlignment = Alignment.Center
    ) {
        if (artBitmap != null) {
            Image(
                bitmap = artBitmap,
                contentDescription = titleText,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(sizeDp * 0.44f)
            )
        }
    }
}

@Composable
private fun TrackHeader(
    playbackState: MediaPlaybackState,
    showAlbumArt: Boolean,
    isPreviewSample: Boolean,
    modifier: Modifier = Modifier
) {
    val artBitmap = remember(playbackState.albumArt) {
        playbackState.albumArt?.asImageBitmap()
    }
    val consumeTapSource = remember { MutableInteractionSource() }
    val (titleText, artistText) = rememberTrackLabels(
        playbackState = playbackState,
        isPreviewSample = isPreviewSample
    )

    Row(
        modifier = modifier.clickable(
            interactionSource = consumeTapSource,
            indication = null,
            onClick = {}
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showAlbumArt) {
            AlbumArtBox(
                artBitmap = artBitmap,
                titleText = titleText,
                sizeDp = 48.dp,
                cornerRadiusDp = 8.dp
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = titleText,
                color = Color.White,
                fontSize = 15.sp,
                fontFamily = LyricFonts.GoogleSansFontFamily,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = artistText,
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 13.sp,
                fontFamily = LyricFonts.GoogleSansFontFamily,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NotificationIconsRow(icons: List<NotificationIconModel>) {
    val displayed = icons.take(3)
    val hasOverflow = icons.size > 3

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        displayed.forEach { item ->
            val bitmap = remember(item.iconBitmap) { item.iconBitmap?.asImageBitmap() }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.82f)),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        if (hasOverflow) {
            Box(
                modifier = Modifier
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.72f))
            )
        }
    }
}

@Composable
private fun BatteryStatusBadge(
    levelPercent: Int,
    isCharging: Boolean
) {
    val accentColor = when {
        isCharging -> Color(0xFF69F09C).copy(alpha = 0.90f)
        levelPercent <= 15 -> Color(0xFFFF7A7A).copy(alpha = 0.88f)
        else -> Color.White.copy(alpha = 0.82f)
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(
            modifier = Modifier
                .size(width = 18.dp, height = 10.dp)
                .semantics {
                    contentDescription = "Battery $levelPercent percent"
                }
        ) {
            val tipW = 1.8.dp.toPx()
            val bodyW = size.width - tipW - 1.dp.toPx()
            val strokeW = 1.2.dp.toPx()
            val bodyRadius = CornerRadius(2.2.dp.toPx(), 2.2.dp.toPx())

            drawRoundRect(
                color = accentColor,
                topLeft = Offset(0f, strokeW / 2f),
                size = Size(bodyW, size.height - strokeW),
                cornerRadius = bodyRadius,
                style = Stroke(width = strokeW)
            )

            drawRoundRect(
                color = accentColor,
                topLeft = Offset(bodyW + 1.dp.toPx(), size.height * 0.28f),
                size = Size(tipW, size.height * 0.44f),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )

            val pad = strokeW * 1.35f
            val innerMaxW = (bodyW - pad * 2f).coerceAtLeast(0f)
            val fillW = innerMaxW * (levelPercent.coerceIn(0, 100) / 100f)
            if (fillW > 0.5f) {
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(pad, pad),
                    size = Size(fillW, (size.height - pad * 2f).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
                )
            }
        }

        Text(
            text = "$levelPercent%",
            color = accentColor,
            fontSize = 11.5.sp,
            fontFamily = LyricFonts.GoogleSansFontFamily,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

private data class BatteryStatus(
    val levelPercent: Int = -1,
    val isCharging: Boolean = false
)

@Composable
private fun rememberBatteryStatus(): BatteryStatus {
    val context = LocalContext.current
    var status by remember { mutableStateOf(readBatteryStatus(context, null)) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                status = readBatteryStatus(context, intent)
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }.getOrNull()
        status = readBatteryStatus(context, sticky)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    return status
}

private fun readBatteryStatus(context: Context, intent: Intent?): BatteryStatus {
    val levelFromIntent = intent?.let {
        val level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
    } ?: -1

    val resolvedLevel = if (levelFromIntent in 0..100) {
        levelFromIntent
    } else {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } ?: -1
    }

    val batteryStatusExtra = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val isCharging = batteryStatusExtra == BatteryManager.BATTERY_STATUS_CHARGING ||
        (batteryStatusExtra == BatteryManager.BATTERY_STATUS_FULL && plugged != 0)

    return BatteryStatus(levelPercent = resolvedLevel, isCharging = isCharging)
}

@Composable
private fun MediaControlsSection(
    playbackState: MediaPlaybackState,
    displayPositionMs: Long,
    brightnessPercent: Int,
    isSamplePreview: Boolean,
    pauseCountdownSeconds: Int,
    compactLandscape: Boolean,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onAdjustBrightness: (Int) -> Unit
) {
    val controlsEnabled = playbackState.isControllerConnected || isSamplePreview
    var draggingPositionMs by remember { mutableStateOf<Long?>(null) }
    val shownPositionMs = draggingPositionMs ?: displayPositionMs
    val consumeTapSource = remember { MutableInteractionSource() }
    var brightnessTapCount by remember { mutableIntStateOf(0) }
    var showBrightnessPercent by remember { mutableStateOf(false) }

    LaunchedEffect(brightnessTapCount) {
        if (brightnessTapCount > 0) {
            showBrightnessPercent = true
            delay(1_400L)
            showBrightnessPercent = false
        }
    }

    val remainingMs = if (playbackState.durationMs > 0L) {
        (playbackState.durationMs - shownPositionMs).coerceAtLeast(0L)
    } else {
        0L
    }
    val timeTextStyle = remember {
        TextStyle(
            fontFamily = LyricFonts.GoogleSansFontFamily,
            fontFeatureSettings = "tnum"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = consumeTapSource,
                indication = null,
                onClick = {}
            )
            .padding(horizontal = if (compactLandscape) 0.dp else 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val statusText = when {
            !controlsEnabled -> "Music player disconnected"
            !playbackState.playbackError.isNullOrBlank() -> playbackState.playbackError
            pauseCountdownSeconds > 0 -> "Playback paused • Exiting in ${pauseCountdownSeconds}s"
            else -> null
        }

        if (statusText != null) {
            Text(
                text = statusText,
                color = Color.White.copy(alpha = 0.58f),
                fontSize = if (compactLandscape) 11.sp else 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = if (compactLandscape) 4.dp else 10.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compactLandscape) 8.dp else 10.dp)
        ) {
            Text(
                text = TimeFormatter.formatElapsed(shownPositionMs),
                color = Color.White.copy(alpha = 0.54f),
                fontSize = if (compactLandscape) 11.sp else 12.5.sp,
                fontWeight = FontWeight.Medium,
                style = timeTextStyle
            )

            AodProgressSlider(
                positionMs = shownPositionMs,
                durationMs = playbackState.durationMs,
                enabled = controlsEnabled && playbackState.durationMs > 0L,
                onSeekCommit = onSeek,
                onDragPositionChanged = { draggingPositionMs = it },
                modifier = Modifier.weight(1f)
            )

            Text(
                text = "-${TimeFormatter.formatElapsed(remainingMs)}",
                color = Color.White.copy(alpha = 0.54f),
                fontSize = if (compactLandscape) 11.sp else 12.5.sp,
                fontWeight = FontWeight.Medium,
                style = timeTextStyle
            )
        }

        Spacer(modifier = Modifier.height(if (compactLandscape) 6.dp else 22.dp))

        val iconTint = if (controlsEnabled) {
            Color.White
        } else {
            Color.White.copy(alpha = 0.28f)
        }

        if (compactLandscape) {
            TransportButtonsRow(
                isPlaying = playbackState.isPlaying,
                controlsEnabled = controlsEnabled,
                iconTint = iconTint,
                skipSizeDp = 36,
                skipIconSizeDp = 24,
                playSizeDp = 42,
                playIconSizeDp = 26,
                spacingDp = 14.dp,
                onSkipPrevious = onSkipPrevious,
                onTogglePlayPause = onTogglePlayPause,
                onSkipNext = onSkipNext
            )

            Spacer(modifier = Modifier.height(4.dp))

            BrightnessAdjustRow(
                brightnessPercent = brightnessPercent,
                showBrightnessPercent = showBrightnessPercent,
                inlinePercentLabel = true,
                timeTextStyle = timeTextStyle,
                onAdjustBrightness = { delta ->
                    brightnessTapCount++
                    onAdjustBrightness(delta)
                }
            )
        } else {
            Box(modifier = Modifier.fillMaxWidth()) {
                BrightnessAdjustRow(
                    brightnessPercent = brightnessPercent,
                    showBrightnessPercent = showBrightnessPercent,
                    inlinePercentLabel = false,
                    timeTextStyle = timeTextStyle,
                    onAdjustBrightness = { delta ->
                        brightnessTapCount++
                        onAdjustBrightness(delta)
                    },
                    modifier = Modifier.align(Alignment.CenterStart)
                )

                TransportButtonsRow(
                    isPlaying = playbackState.isPlaying,
                    controlsEnabled = controlsEnabled,
                    iconTint = iconTint,
                    skipSizeDp = 44,
                    skipIconSizeDp = 30,
                    playSizeDp = 52,
                    playIconSizeDp = 32,
                    spacingDp = 18.dp,
                    onSkipPrevious = onSkipPrevious,
                    onTogglePlayPause = onTogglePlayPause,
                    onSkipNext = onSkipNext,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }
}

@Composable
private fun TransportButtonsRow(
    isPlaying: Boolean,
    controlsEnabled: Boolean,
    iconTint: Color,
    skipSizeDp: Int,
    skipIconSizeDp: Int,
    playSizeDp: Int,
    playIconSizeDp: Int,
    spacingDp: Dp,
    onSkipPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacingDp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppleMediaIconButton(
            contentDescription = "Previous track",
            enabled = controlsEnabled,
            sizeDp = skipSizeDp,
            iconSizeDp = skipIconSizeDp,
            onClick = onSkipPrevious
        ) {
            drawDoubleTriangle(tint = iconTint, pointRight = false)
        }

        AppleMediaIconButton(
            contentDescription = if (isPlaying) "Pause" else "Play",
            enabled = controlsEnabled,
            sizeDp = playSizeDp,
            iconSizeDp = playIconSizeDp,
            onClick = onTogglePlayPause
        ) {
            if (isPlaying) {
                drawChunkyPause(tint = iconTint)
            } else {
                drawChunkyPlay(tint = iconTint)
            }
        }

        AppleMediaIconButton(
            contentDescription = "Next track",
            enabled = controlsEnabled,
            sizeDp = skipSizeDp,
            iconSizeDp = skipIconSizeDp,
            onClick = onSkipNext
        ) {
            drawDoubleTriangle(tint = iconTint, pointRight = true)
        }
    }
}

@Composable
private fun BrightnessAdjustRow(
    brightnessPercent: Int,
    showBrightnessPercent: Boolean,
    inlinePercentLabel: Boolean,
    timeTextStyle: TextStyle,
    onAdjustBrightness: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val buttons = @Composable {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(
                        enabled = brightnessPercent > 1,
                        role = Role.Button,
                        onClick = { onAdjustBrightness(-2) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrightnessLow,
                    contentDescription = "Decrease brightness by 2 percent",
                    tint = if (brightnessPercent > 1) {
                        Color.White.copy(alpha = 0.68f)
                    } else {
                        Color.White.copy(alpha = 0.24f)
                    },
                    modifier = Modifier.size(17.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(
                        enabled = brightnessPercent < 100,
                        role = Role.Button,
                        onClick = { onAdjustBrightness(2) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrightnessHigh,
                    contentDescription = "Increase brightness by 2 percent",
                    tint = if (brightnessPercent < 100) {
                        Color.White.copy(alpha = 0.68f)
                    } else {
                        Color.White.copy(alpha = 0.24f)
                    },
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }

    if (inlinePercentLabel) {
        Box(modifier = modifier.fillMaxWidth()) {
            Box(modifier = Modifier.align(Alignment.Center)) {
                buttons()
            }
            AnimatedVisibility(
                visible = showBrightnessPercent,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp)
            ) {
                Text(
                    text = "$brightnessPercent%",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    style = timeTextStyle
                )
            }
        }
    } else {
        Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
            AnimatedVisibility(
                visible = showBrightnessPercent,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Text(
                    text = "$brightnessPercent%",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    style = timeTextStyle,
                    modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)
                )
            }
            buttons()
        }
    }
}

@Composable
private fun AppleMediaIconButton(
    contentDescription: String,
    enabled: Boolean,
    sizeDp: Int,
    iconSizeDp: Int,
    onClick: () -> Unit,
    onDraw: DrawScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .semantics {
                this.contentDescription = contentDescription
            }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(iconSizeDp.dp)) {
            onDraw()
        }
    }
}

private fun DrawScope.drawDoubleTriangle(tint: Color, pointRight: Boolean) {
    val w = size.width
    val h = size.height
    val strokeWidth = w * 0.11f
    val halfTriW = w * 0.43f
    val triH = h * 0.56f
    val topY = (h - triH) / 2f
    val midY = h / 2f
    val bottomY = topY + triH
    val overlap = w * 0.04f

    fun trianglePath(tipX: Float, baseX: Float): Path = Path().apply {
        moveTo(tipX, midY)
        lineTo(baseX, topY + strokeWidth * 0.45f)
        lineTo(baseX, bottomY - strokeWidth * 0.45f)
        close()
    }

    val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val paths = if (pointRight) {
        val leftBase = w * 0.10f
        val leftTip = leftBase + halfTriW
        val rightBase = leftTip - overlap
        val rightTip = rightBase + halfTriW
        listOf(trianglePath(leftTip, leftBase), trianglePath(rightTip, rightBase))
    } else {
        val rightBase = w * 0.90f
        val rightTip = rightBase - halfTriW
        val leftBase = rightTip + overlap
        val leftTip = leftBase - halfTriW
        listOf(trianglePath(leftTip, leftBase), trianglePath(rightTip, rightBase))
    }

    paths.forEach { path ->
        drawPath(path = path, color = tint, style = Fill)
        drawPath(path = path, color = tint, style = stroke)
    }
}

private fun DrawScope.drawChunkyPause(tint: Color) {
    val w = size.width
    val h = size.height
    val barWidth = w * 0.25f
    val barHeight = h * 0.78f
    val gap = w * 0.18f
    val totalWidth = barWidth * 2f + gap
    val startX = (w - totalWidth) / 2f
    val topY = (h - barHeight) / 2f
    val radius = CornerRadius(w * 0.075f, w * 0.075f)

    drawRoundRect(
        color = tint,
        topLeft = Offset(startX, topY),
        size = Size(barWidth, barHeight),
        cornerRadius = radius
    )
    drawRoundRect(
        color = tint,
        topLeft = Offset(startX + barWidth + gap, topY),
        size = Size(barWidth, barHeight),
        cornerRadius = radius
    )
}

private fun DrawScope.drawChunkyPlay(tint: Color) {
    val w = size.width
    val h = size.height
    val strokeWidth = w * 0.12f
    val leftX = w * 0.24f
    val rightX = w * 0.84f
    val topY = h * 0.14f
    val bottomY = h * 0.86f
    val path = Path().apply {
        moveTo(leftX, topY)
        lineTo(rightX, h / 2f)
        lineTo(leftX, bottomY)
        close()
    }
    drawPath(path = path, color = tint, style = Fill)
    drawPath(
        path = path,
        color = tint,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun formatClock(use24Hour: Boolean): String {
    val pattern = if (use24Hour) "HH:mm" else "h:mm"
    return LocalTime.now().format(DateTimeFormatter.ofPattern(pattern))
}
