package com.lyricaod.presentation.aod

import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyricaod.domain.model.LyricFont
import com.lyricaod.domain.model.LyricLine
import com.lyricaod.presentation.theme.LyricFonts
import com.lyricaod.presentation.theme.ResolvedLyricTypography
import kotlin.math.abs

private val LyricScrollEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private val NO_LYRICS_PHRASES = listOf(
    "Lost in the rhythm.",
    "Let the music speak.",
    "Just you and the music."
)

/**
 * Left-aligned minimalist lyrics viewport with smooth vertical scrolling between lines,
 * 60 FPS word-by-word karaoke highlighting using [LyricFont], and poetic no-lyrics placeholders.
 */
@Composable
fun KaraokeLyricsDisplay(
    lines: List<LyricLine>,
    snapshot: LyricsDisplaySnapshot,
    trackIdentity: String,
    currentFontSizeSp: Float,
    lyricFont: LyricFont,
    uppercase: Boolean = false,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val typography = remember(lyricFont) { LyricFonts.resolve(lyricFont) }
    val locale = LocalLocale.current.platformLocale

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.CenterStart
    ) {
        when {
            snapshot.isLoading -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color.White.copy(alpha = 0.8f),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = "Loading synced lyrics…",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 15.sp,
                        fontFamily = LyricFonts.GoogleSansFontFamily,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            !snapshot.lyricsAvailable || lines.isEmpty() -> {
                val phrase = remember(trackIdentity) {
                    val index = abs(trackIdentity.hashCode()) % NO_LYRICS_PHRASES.size
                    NO_LYRICS_PHRASES[index]
                }
                val isTransientError = snapshot.errorMessage != null &&
                    !snapshot.errorMessage.contains("No synced", ignoreCase = true) &&
                    !snapshot.errorMessage.contains("Unavailable", ignoreCase = true) &&
                    !snapshot.errorMessage.contains("Instrumental", ignoreCase = true)

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (uppercase) phrase.uppercase(locale) else phrase,
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = currentFontSizeSp.sp,
                        lineHeight = (currentFontSizeSp * 1.18f).sp,
                        fontFamily = typography.fontFamily,
                        fontWeight = typography.activeWeight
                    )
                    Text(
                        text = if (isTransientError) {
                            "No lyrics available for this song • ${snapshot.errorMessage}"
                        } else {
                            "No lyrics available for this song"
                        },
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 12.sp,
                        fontFamily = LyricFonts.GoogleSansFontFamily,
                        fontWeight = FontWeight.Normal
                    )
                    if (isTransientError) {
                        TextButton(onClick = onRetry) {
                            Text(
                                text = "Retry",
                                color = Color.White,
                                fontFamily = LyricFonts.GoogleSansFontFamily
                            )
                        }
                    }
                }
            }

            else -> {
                ScrollingLyricsViewport(
                    lines = lines,
                    snapshot = snapshot,
                    trackIdentity = trackIdentity,
                    currentFontSizeSp = currentFontSizeSp,
                    typography = typography,
                    uppercase = uppercase
                )
            }
        }
    }
}

@Composable
private fun ScrollingLyricsViewport(
    lines: List<LyricLine>,
    snapshot: LyricsDisplaySnapshot,
    trackIdentity: String,
    currentFontSizeSp: Float,
    typography: ResolvedLyricTypography,
    uppercase: Boolean
) {
    val locale = LocalLocale.current.platformLocale
    val listState = rememberLazyListState()
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var lastScrolledIndex by remember(trackIdentity) { mutableIntStateOf(-999) }

    val targetIndex = snapshot.currentLineIndex.coerceIn(0, lines.lastIndex)
    val focalTopPx = (viewportHeightPx * 0.27f).toInt()

    // Capture target item's pre-recomposition Y so height shrinking above it never causes a snap.
    val beforeTransitionOffset = remember(trackIdentity, targetIndex) {
        listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }?.offset
    }

    LaunchedEffect(trackIdentity, targetIndex, focalTopPx) {
        if (viewportHeightPx <= 0 || lines.isEmpty()) return@LaunchedEffect

        // Wait one frame so newly transitioned previous/current line heights are measured in layoutInfo.
        withFrameNanos { }

        val visibleAfter = listState.layoutInfo.visibleItemsInfo
        val afterOffset = visibleAfter.firstOrNull { it.index == targetIndex }?.offset
        val deltaSteps = abs(targetIndex - lastScrolledIndex)

        when {
            lastScrolledIndex == -999 -> {
                listState.scrollToItem(index = targetIndex, scrollOffset = -focalTopPx)
            }

            beforeTransitionOffset != null && afterOffset != null && deltaSteps in 1..3 -> {
                val layoutCompensation = (afterOffset - beforeTransitionOffset).toFloat()
                if (layoutCompensation != 0f) {
                    listState.scrollBy(layoutCompensation)
                }
                val travel = (beforeTransitionOffset - focalTopPx).toFloat()
                if (abs(travel) > 1f) {
                    listState.animateScrollBy(
                        value = travel,
                        animationSpec = tween(durationMillis = 500, easing = LyricScrollEasing)
                    )
                }
            }

            afterOffset != null && deltaSteps <= 6 -> {
                val travel = (afterOffset - focalTopPx).toFloat()
                if (abs(travel) > 1f) {
                    listState.animateScrollBy(
                        value = travel,
                        animationSpec = tween(durationMillis = 480, easing = LyricScrollEasing)
                    )
                }
            }

            else -> {
                listState.scrollToItem(index = targetIndex, scrollOffset = -focalTopPx)
            }
        }
        lastScrolledIndex = targetIndex
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            userScrollEnabled = false,
            contentPadding = PaddingValues(top = 64.dp, bottom = 180.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { viewportHeightPx = it.height }
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.10f to Color.Black,
                            0.84f to Color.Black,
                            1.0f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            itemsIndexed(
                items = lines,
                key = { index, line -> "${trackIdentity}_${index}_${line.startTimeMs}" }
            ) { index, line ->
                val isBeforeActive = snapshot.currentLineIndex < 0
                val distance = index - snapshot.currentLineIndex
                val isCurrent = !isBeforeActive && index == snapshot.currentLineIndex

                val targetAlpha = when {
                    isBeforeActive -> if (index == 0) 0.52f else 0.24f
                    distance < -1 -> 0.14f
                    distance == -1 -> 0.27f
                    distance == 0 -> 1.0f
                    distance == 1 -> 0.56f
                    distance == 2 -> 0.36f
                    else -> 0.18f
                }
                val targetBlur = when {
                    isBeforeActive -> if (index <= 1) 0f else 1.5f
                    distance == 0 -> 0f
                    distance == 1 -> 0f
                    distance == 2 -> 1.0f
                    else -> 2.2f
                }

                val animatedAlpha by animateFloatAsState(
                    targetValue = targetAlpha,
                    animationSpec = tween(durationMillis = 380, easing = LyricScrollEasing),
                    label = "lyric_line_alpha"
                )
                val animatedBlurDp by animateDpAsState(
                    targetValue = targetBlur.dp,
                    animationSpec = tween(durationMillis = 380),
                    label = "lyric_line_blur"
                )

                if (isCurrent) {
                    CurrentLyricText(
                        line = line,
                        isWordSynchronized = snapshot.isWordSynchronized,
                        activeWordIndex = snapshot.activeWordIndex,
                        activeWordProgress = snapshot.activeWordProgress,
                        fontSizeSp = currentFontSizeSp,
                        typography = typography,
                        uppercase = uppercase
                    )
                } else {
                    val scale = when {
                        isBeforeActive && index == 0 -> 0.62f
                        distance == -1 -> 0.54f
                        distance == 1 -> 0.62f
                        distance == 2 -> 0.56f
                        else -> 0.50f
                    }
                    val lineSizeSp = (currentFontSizeSp * scale).coerceIn(12f, 20f)
                    val shownText = when {
                        line.isInstrumentalGap -> "•••"
                        uppercase -> line.text.uppercase(locale)
                        else -> line.text
                    }
                    Text(
                        text = shownText,
                        color = Color.White.copy(alpha = animatedAlpha),
                        fontSize = lineSizeSp.sp,
                        fontFamily = typography.fontFamily,
                        fontWeight = typography.adjacentWeight,
                        letterSpacing = (-0.2).sp,
                        lineHeight = (lineSizeSp * 1.20f).sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .optionalBlur(animatedBlurDp)
                    )
                }
            }
        }

        if (snapshot.sourceLabel.isNotBlank()) {
            Text(
                text = snapshot.sourceLabel,
                color = Color.White.copy(alpha = 0.34f),
                fontSize = 11.sp,
                fontFamily = LyricFonts.GoogleSansFontFamily,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
            )
        }
    }
}

@Composable
private fun CurrentLyricText(
    line: LyricLine?,
    isWordSynchronized: Boolean,
    activeWordIndex: Int,
    activeWordProgress: Float,
    fontSizeSp: Float,
    typography: ResolvedLyricTypography,
    uppercase: Boolean
) {
    val locale = LocalLocale.current.platformLocale
    val density = LocalDensity.current
    val activeWordGlowBlurPx = with(density) { 12.dp.toPx() }
    val lineGlowBlurPx = with(density) { 9.dp.toPx() }
    val upcomingWordGlowBlurPx = with(density) { 5.dp.toPx() }

    if (line == null || line.isInstrumentalGap) {
        Text(
            text = "•••",
            color = Color.White.copy(alpha = 0.55f),
            fontSize = fontSizeSp.sp,
            fontFamily = typography.fontFamily,
            fontWeight = typography.activeWeight,
            textAlign = TextAlign.Start,
            style = TextStyle(
                shadow = Shadow(
                    color = Color.White.copy(alpha = 0.45f),
                    blurRadius = lineGlowBlurPx
                )
            ),
            modifier = Modifier.fillMaxWidth()
        )
        return
    }

    if (!isWordSynchronized || line.words.size <= 1) {
        Text(
            text = if (uppercase) line.text.uppercase(locale) else line.text,
            color = Color.White,
            fontSize = fontSizeSp.sp,
            fontFamily = typography.fontFamily,
            fontWeight = typography.activeWeight,
            letterSpacing = (-0.4).sp,
            lineHeight = (fontSizeSp * 1.18f).sp,
            textAlign = TextAlign.Start,
            style = TextStyle(
                shadow = Shadow(
                    color = Color.White.copy(alpha = 0.72f),
                    blurRadius = lineGlowBlurPx
                )
            ),
            modifier = Modifier.fillMaxWidth()
        )
        return
    }

    val clampedProgress = activeWordProgress.coerceIn(0f, 1f)
    val eased = 1f - (1f - clampedProgress) * (1f - clampedProgress)
    val currentAlpha = 0.42f + (0.58f * eased)
    val handoffProgress = (clampedProgress / 0.40f).coerceIn(0f, 1f)
    val prevWordGlowAlpha = 0.62f + (0.28f * (1f - handoffProgress))
    val prevWordGlowRadius = lineGlowBlurPx + ((activeWordGlowBlurPx - lineGlowBlurPx) * (1f - handoffProgress))

    val annotated = buildAnnotatedString {
        line.words.forEachIndexed { index, word ->
            val style = when {
                index == activeWordIndex - 1 -> SpanStyle(
                    color = Color.White,
                    fontWeight = typography.activeWeight,
                    shadow = Shadow(
                        color = Color.White.copy(alpha = prevWordGlowAlpha),
                        blurRadius = prevWordGlowRadius
                    )
                )
                index < activeWordIndex -> SpanStyle(
                    color = Color.White,
                    fontWeight = typography.activeWeight,
                    shadow = Shadow(
                        color = Color.White.copy(alpha = 0.62f),
                        blurRadius = lineGlowBlurPx
                    )
                )
                index == activeWordIndex -> SpanStyle(
                    color = Color.White.copy(alpha = currentAlpha),
                    fontWeight = typography.activeWeight,
                    shadow = Shadow(
                        color = Color.White.copy(alpha = (0.32f + 0.63f * eased).coerceAtMost(0.95f)),
                        blurRadius = activeWordGlowBlurPx * (0.68f + 0.42f * eased)
                    )
                )
                else -> SpanStyle(
                    color = Color.White.copy(alpha = 0.38f),
                    fontWeight = typography.activeWeight,
                    shadow = Shadow(
                        color = Color.White.copy(alpha = 0.22f),
                        blurRadius = upcomingWordGlowBlurPx
                    )
                )
            }
            withStyle(style) {
                append(if (uppercase) word.text.uppercase(locale) else word.text)
            }
        }
    }

    Text(
        text = annotated,
        fontSize = fontSizeSp.sp,
        fontFamily = typography.fontFamily,
        letterSpacing = (-0.4).sp,
        lineHeight = (fontSizeSp * 1.18f).sp,
        textAlign = TextAlign.Start,
        modifier = Modifier.fillMaxWidth()
    )
}

private fun Modifier.optionalBlur(radius: Dp): Modifier {
    return if (radius > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(radius)
    } else {
        this
    }
}
