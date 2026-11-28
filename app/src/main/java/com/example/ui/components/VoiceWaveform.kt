package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun VoiceWaveform(
    totalDurationSec: Int,
    isFromMe: Boolean,
    modifier: Modifier = Modifier
) {
    var isPlaying by remember { mutableStateOf(false) }
    var playbackProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            val totalMillis = (totalDurationSec.coerceAtLeast(3)) * 1000L
            val step = 100L
            while (playbackProgress < 1f && isPlaying) {
                delay(step)
                playbackProgress = (playbackProgress + (step.toFloat() / totalMillis)).coerceAtMost(1f)
            }
            if (playbackProgress >= 1f) {
                isPlaying = false
                playbackProgress = 0f
            }
        }
    }

    val primaryColor = if (isFromMe) Color.White else MaterialTheme.colorScheme.primary
    val secondaryColor = if (isFromMe) Color.White.copy(alpha = 0.4f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val buttonBg = if (isFromMe) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)

    // Predefined heights for waveform representation
    val waveHeights = remember {
        listOf(
            0.35f, 0.6f, 0.9f, 0.45f, 0.8f, 1.0f, 0.65f, 0.4f, 0.85f, 0.95f,
            0.5f, 0.75f, 0.9f, 0.6f, 0.4f, 0.7f, 0.85f, 0.45f, 0.3f, 0.65f
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .padding(vertical = 4.dp)
            .width(220.dp)
    ) {
        // Play / Pause Circle
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(buttonBg)
                .clickable {
                    if (isPlaying) {
                        isPlaying = false
                    } else {
                        if (playbackProgress >= 1f) playbackProgress = 0f
                        isPlaying = true
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pause voice note" else "Play voice note",
                tint = primaryColor,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            // Bars
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(28.dp)
                    .clickable {
                        // Seeking simulation
                        playbackProgress = (playbackProgress + 0.3f) % 1f
                    }
            ) {
                waveHeights.forEachIndexed { index, weight ->
                    val barFraction = index.toFloat() / waveHeights.size
                    val hasPlayed = barFraction <= playbackProgress
                    val animatedHeight by animateFloatAsState(
                        targetValue = if (isPlaying) weight * (0.8f + (index % 3) * 0.1f) else weight,
                        label = "waveHeight"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((24 * animatedHeight).coerceAtLeast(4f).dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (hasPlayed) primaryColor else secondaryColor)
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            val currentSec = (playbackProgress * totalDurationSec).toInt()
            val remainingOrElapsed = if (isPlaying) {
                String.format("%d:%02d", currentSec / 60, currentSec % 60)
            } else {
                String.format("%d:%02d", totalDurationSec / 60, totalDurationSec % 60)
            }

            Text(
                text = remainingOrElapsed,
                fontSize = 11.sp,
                color = if (isFromMe) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
