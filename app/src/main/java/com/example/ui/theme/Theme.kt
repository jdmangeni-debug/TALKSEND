package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val TalkSendDarkColorScheme = darkColorScheme(
    primary = ElectricViolet,
    onPrimary = Color(0xFF14082E),
    primaryContainer = DeepVioletContainer,
    onPrimaryContainer = OnDeepViolet,
    secondary = AcousticCyan,
    onSecondary = Color(0xFF032325),
    secondaryContainer = DeepTealContainer,
    onSecondaryContainer = OnDeepTeal,
    tertiary = SoftLavender,
    onTertiary = Color(0xFF1B0C3D),
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = MidnightPlum,
    onSurface = TextPrimary,
    surfaceVariant = DeepPlumSurface,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLow = MidnightPlum,
    surfaceContainer = DeepPlumSurface,
    surfaceContainerHigh = ElevatedPlumCard,
    surfaceContainerHighest = PlumContainerHigh,
    outline = SubtlePlumStroke,
    outlineVariant = Color(0xFF281F44),
    error = RoseError,
    onError = Color(0xFF2E0411),
    errorContainer = RoseErrorContainer,
    onErrorContainer = OnRoseErrorContainer
)

val TalkSendShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun TalkSendTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TalkSendDarkColorScheme,
        typography = TalkSendTypography,
        shapes = TalkSendShapes,
        content = content
    )
}
