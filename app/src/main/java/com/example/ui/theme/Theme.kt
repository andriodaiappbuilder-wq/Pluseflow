package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val PulseFlowDarkColorScheme = darkColorScheme(
    primary = PulseTeal,
    onPrimary = OnPulseTeal,
    primaryContainer = PulseTealContainer,
    onPrimaryContainer = PulseTeal,
    secondary = VoiceAmber,
    onSecondary = OnVoiceAmber,
    secondaryContainer = VoiceAmberContainer,
    onSecondaryContainer = VoiceAmber,
    tertiary = NeuralLavender,
    onTertiary = OnNeuralLavender,
    tertiaryContainer = NeuralLavenderContainer,
    onTertiaryContainer = NeuralLavender,
    background = ObsidianBg,
    onBackground = CrispSnow,
    surface = SlateSurface,
    onSurface = CrispSnow,
    surfaceVariant = ElevatedGraphite,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = ElevatedGraphite,
    surfaceContainerHigh = HighlightSlate,
    surfaceContainerHighest = HairlineBorder,
    outline = HairlineBorder,
    outlineVariant = ElevatedGraphite,
    error = CoralError,
    onError = ObsidianBg,
    errorContainer = CoralErrorContainer,
    onErrorContainer = CoralError,
)

val PulseFlowShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun PulseFlowTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = PulseFlowDarkColorScheme,
        typography = PulseFlowTypography,
        shapes = PulseFlowShapes,
        content = content,
    )
}
