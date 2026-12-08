package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AcousticCyan
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.SoftLavender
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun AnimatedLiveMicButton(
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "micPulse")
    val outerPulse = infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isActive) 1.24f else 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 900 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "outerPulse"
    )
    val midPulse = infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = if (isActive) 1.14f else 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 700 else 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "midPulse"
    )

    val haloBrush = remember(isActive) {
        Brush.radialGradient(
            colors = listOf(
                (if (isActive) AcousticCyan else ElectricViolet).copy(alpha = 0.28f),
                Color.Transparent
            )
        )
    }
    val ringBrush = remember {
        Brush.linearGradient(
            colors = listOf(ElectricViolet.copy(alpha = 0.7f), AcousticCyan.copy(alpha = 0.6f))
        )
    }
    val coreBrush = remember(isActive) {
        Brush.linearGradient(
            colors = if (isActive) {
                listOf(AcousticCyan, ElectricViolet)
            } else {
                listOf(ElectricViolet, Color(0xFF6B3DF5))
            }
        )
    }

    Box(
        modifier = modifier.size(164.dp),
        contentAlignment = Alignment.Center
    ) {
        // Outer ambient halo (reads animated state inside graphicsLayer to avoid recomposition)
        Box(
            modifier = Modifier
                .size(144.dp)
                .graphicsLayer {
                    val s = outerPulse.value
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .background(haloBrush)
        )
        // Middle resonance ring
        Box(
            modifier = Modifier
                .size(116.dp)
                .graphicsLayer {
                    val s = midPulse.value
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .border(
                    width = 1.5.dp,
                    brush = ringBrush,
                    shape = CircleShape
                )
        )
        // Primary interactive mic core
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(coreBrush)
                .border(1.5.dp, SoftLavender.copy(alpha = 0.65f), CircleShape)
                .clickable(onClick = onClick)
                .testTag("home_live_mic_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = "Start Live AI voice conversation",
                tint = Color(0xFF0E071F),
                modifier = Modifier.size(40.dp)
            )
        }
    }
}

@Composable
fun AudioWaveformVisualizer(
    peaks: List<Double>,
    progressFraction: Float,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    onSeekFraction: ((Float) -> Unit)? = null
) {
    val displayPeaks = remember(peaks) {
        val raw = if (peaks.isEmpty()) {
            List(40) { idx -> 0.24 + 0.56 * abs(sin(idx * 0.65)) }
        } else {
            peaks
        }
        val minVal = raw.minOrNull() ?: 0.0
        val maxVal = raw.maxOrNull() ?: 0.0
        val spread = maxVal - minVal
        if (spread < 0.08) {
            // Re-contour legacy flat peak arrays into crisp speech-like vibration bars
            raw.mapIndexed { idx, v ->
                val base = v.coerceIn(0.16, 0.72)
                val pulse = 0.20 + 0.64 * abs(sin(idx * 0.72 + base * 3.1))
                ((base * 0.35) + (pulse * 0.75)).coerceIn(0.16, 0.96)
            }
        } else {
            raw.map { ((it - minVal) / spread * 0.82 + 0.16).coerceIn(0.16, 1.0) }
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "audioVibration")
    val livePhase = pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vibrationPhase"
    )

    val activeColor = AcousticCyan
    val secondaryActive = ElectricViolet
    val inactiveColor = SoftLavender.copy(alpha = 0.42f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .let { base ->
                if (onSeekFraction != null) {
                    base
                        .pointerInput(displayPeaks) {
                            detectTapGestures { offset ->
                                val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onSeekFraction(fraction)
                            }
                        }
                        .pointerInput(displayPeaks) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                val fraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onSeekFraction(fraction)
                            }
                        }
                } else base
            }
    ) {
        val count = displayPeaks.size
        if (count == 0) return@Canvas
        val barSlotWidth = size.width / count
        val barWidth = (barSlotWidth * 0.56f).coerceIn(2.5.dp.toPx(), 5.dp.toPx())
        val cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
        val centerY = size.height / 2f
        val animPhase = livePhase.value

        for (i in 0 until count) {
            var norm = displayPeaks[i].toFloat().coerceIn(0.14f, 1f)
            val barFraction = (i + 0.5f) / count.toFloat()
            val isPlayed = barFraction <= progressFraction
            if (isPlaying && abs(barFraction - progressFraction) < 0.08f) {
                val ripple = 0.85f + 0.25f * abs(sin(animPhase + i * 0.9f))
                norm = (norm * ripple).coerceIn(0.18f, 1f)
            }
            val barHeight = (size.height * 0.90f * norm).coerceAtLeast(6.dp.toPx())
            val x = i * barSlotWidth + (barSlotWidth - barWidth) / 2f

            drawRoundRect(
                color = if (isPlayed) {
                    if (i % 2 == 0) activeColor else secondaryActive
                } else {
                    inactiveColor
                },
                topLeft = Offset(x, centerY - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = cornerRadius
            )
        }
    }
}

@Composable
fun LiveAcousticWave(
    isAnimating: Boolean,
    amplitude: Float = 0.5f,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "liveWave")
    val phase = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
    ) {
        val currentPhase = phase.value
        val barCount = 28
        val slot = size.width / barCount
        val barWidth = (slot * 0.5f).coerceAtLeast(4.dp.toPx())
        val centerY = size.height / 2f
        val energy = if (isAnimating) amplitude.coerceIn(0.22f, 1f) else 0.14f

        for (i in 0 until barCount) {
            val wave = if (isAnimating) {
                0.35f + 0.65f * ((sin(currentPhase + i * 0.48f) + 1f) / 2f)
            } else {
                0.2f
            }
            val h = (size.height * 0.85f * wave * energy).coerceAtLeast(6.dp.toPx())
            val x = i * slot + (slot - barWidth) / 2f
            drawRoundRect(
                color = if (i % 2 == 0) primary else secondary,
                topLeft = Offset(x, centerY - h / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSeconds / 60L
    val secs = totalSeconds % 60L
    return String.format("%d:%02d", mins, secs)
}
