package com.lyricaod.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lyricaod.domain.model.ServiceStatusLevel

@Composable
fun StatusIndicatorRow(
    label: String,
    statusText: String,
    level: ServiceStatusLevel,
    modifier: Modifier = Modifier
) {
    val dotColor = when (level) {
        ServiceStatusLevel.CONNECTED -> Color(0xFF1DB954)
        ServiceStatusLevel.WARNING -> Color(0xFFF5A623)
        ServiceStatusLevel.DISCONNECTED -> Color(0xFF6E6E78)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = if (level == ServiceStatusLevel.CONNECTED) {
                Color(0xFF69F09C)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}
