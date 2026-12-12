package com.lyricaod.presentation.aod

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * Apple Music-style pill progress bar with rounded ends and no thumb circle.
 * Consumes drag and tap gestures locally so seeking never triggers double-tap exit.
 */
@Composable
fun AodProgressSlider(
    positionMs: Long,
    durationMs: Long,
    enabled: Boolean,
    onSeekCommit: (Long) -> Unit,
    onDragPositionChanged: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(0L)
    val baseFraction = if (safeDuration > 0L) {
        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(baseFraction) }
    val activeFraction = if (isDragging) dragFraction else baseFraction

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(enabled, safeDuration) {
                if (!enabled || safeDuration <= 0L) return@pointerInput
                detectTapGestures { offset ->
                    val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeekCommit((fraction * safeDuration).toLong())
                }
            }
            .pointerInput(enabled, safeDuration) {
                if (!enabled || safeDuration <= 0L) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        dragFraction = fraction
                        onDragPositionChanged((fraction * safeDuration).toLong())
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val fraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        dragFraction = fraction
                        onDragPositionChanged((fraction * safeDuration).toLong())
                    },
                    onDragEnd = {
                        isDragging = false
                        onDragPositionChanged(null)
                        onSeekCommit((dragFraction * safeDuration).toLong())
                    },
                    onDragCancel = {
                        isDragging = false
                        onDragPositionChanged(null)
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val barHeight = if (isDragging) 8.dp.toPx() else 6.5.dp.toPx()
            val topY = (size.height - barHeight) / 2f
            val cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f)

            val trackColor = if (enabled) {
                Color.White.copy(alpha = 0.20f)
            } else {
                Color.White.copy(alpha = 0.10f)
            }
            val fillColor = when {
                !enabled -> Color.White.copy(alpha = 0.25f)
                isDragging -> Color.White.copy(alpha = 0.90f)
                else -> Color.White.copy(alpha = 0.56f)
            }

            val pillPath = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = 0f,
                        top = topY,
                        right = size.width,
                        bottom = topY + barHeight,
                        cornerRadius = cornerRadius
                    )
                )
            }

            clipPath(pillPath) {
                drawRect(
                    color = trackColor,
                    topLeft = Offset(0f, topY),
                    size = Size(size.width, barHeight)
                )

                val fillWidth = (size.width * activeFraction).coerceIn(0f, size.width)
                if (fillWidth > 0f) {
                    drawRect(
                        color = fillColor,
                        topLeft = Offset(0f, topY),
                        size = Size(fillWidth, barHeight)
                    )
                }
            }
        }
    }
}
