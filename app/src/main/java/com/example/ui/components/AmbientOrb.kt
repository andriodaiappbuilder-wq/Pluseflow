package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.AiOrbMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AmbientOrb(
    mode: AiOrbMode,
    rmsLevel: Float,
    tiltNormalized: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 196.dp,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLowest

    val coreAccent = when (mode) {
        AiOrbMode.SPEAKING -> secondaryColor
        AiOrbMode.LISTENING -> primaryColor
        AiOrbMode.THINKING -> tertiaryColor
        AiOrbMode.IDLE -> primaryColor.copy(alpha = 0.78f)
    }
    val secondaryAccent = when (mode) {
        AiOrbMode.SPEAKING -> primaryColor
        AiOrbMode.LISTENING -> tertiaryColor
        AiOrbMode.THINKING -> secondaryColor
        AiOrbMode.IDLE -> secondaryColor.copy(alpha = 0.45f)
    }

    val transition = rememberInfiniteTransition(label = "orb_transition")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (mode) {
                    AiOrbMode.THINKING -> 1600
                    AiOrbMode.SPEAKING -> 2200
                    AiOrbMode.LISTENING -> 2600
                    AiOrbMode.IDLE -> 5400
                },
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_phase",
    )
    val breathe by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (mode) {
                    AiOrbMode.SPEAKING -> 620
                    AiOrbMode.LISTENING -> 900
                    AiOrbMode.THINKING -> 1100
                    AiOrbMode.IDLE -> 2800
                },
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orb_breathe",
    )
    val smoothRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 280f),
        label = "orb_rms",
    )
    val smoothTilt by animateFloatAsState(
        targetValue = tiltNormalized.coerceIn(-1f, 1f),
        animationSpec = spring(stiffness = 180f),
        label = "orb_tilt",
    )

    val a11yDescription = when (mode) {
        AiOrbMode.IDLE -> "PulseFlow AI orb. Tap to speak."
        AiOrbMode.LISTENING -> "PulseFlow is listening. Tap to pause."
        AiOrbMode.THINKING -> "PulseFlow is thinking."
        AiOrbMode.SPEAKING -> "PulseFlow is speaking. Tap to interrupt."
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .testTag("ai_voice_orb")
            .semantics { contentDescription = a11yDescription }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = size / 2f, color = coreAccent),
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseRadius = this.size.minDimension * 0.30f
            val center = Offset(
                x = this.size.width / 2f + smoothTilt * 10f,
                y = this.size.height / 2f,
            )
            val energyBoost = 1f + smoothRms * 0.24f

            // Outer ambient nebula glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreAccent.copy(alpha = 0.28f + smoothRms * 0.16f),
                        secondaryAccent.copy(alpha = 0.12f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = baseRadius * 2.15f * breathe * energyBoost,
                ),
                radius = baseRadius * 2.15f * breathe * energyBoost,
                center = center,
            )

            // Concentric harmonic rings
            val ringCount = if (mode == AiOrbMode.SPEAKING || mode == AiOrbMode.LISTENING) 3 else 2
            for (i in 1..ringCount) {
                val ringScale = 1.18f + i * 0.22f + sin(phase + i * 1.4f) * (0.04f + smoothRms * 0.08f)
                drawCircle(
                    color = (if (i % 2 == 0) secondaryAccent else coreAccent).copy(
                        alpha = (0.38f - i * 0.09f).coerceAtLeast(0.08f)
                    ),
                    radius = baseRadius * ringScale * energyBoost,
                    center = center,
                    style = Stroke(width = if (mode == AiOrbMode.SPEAKING) 3.2f else 2.0f),
                )
            }

            // Organic fluid waveform blob
            val blobPath = Path()
            val segments = 64
            for (step in 0..segments) {
                val angle = (step.toFloat() / segments) * (2f * PI).toFloat()
                val wobbleAmp = when (mode) {
                    AiOrbMode.SPEAKING -> 0.08f + smoothRms * 0.12f
                    AiOrbMode.LISTENING -> 0.06f + smoothRms * 0.10f
                    AiOrbMode.THINKING -> 0.07f
                    AiOrbMode.IDLE -> 0.025f
                }
                val wave = sin(angle * 3f + phase) * wobbleAmp + cos(angle * 2f - phase * 1.3f) * wobbleAmp * 0.7f
                val r = baseRadius * breathe * energyBoost * (1f + wave)
                val x = center.x + cos(angle) * r
                val y = center.y + sin(angle) * r
                if (step == 0) blobPath.moveTo(x, y) else blobPath.lineTo(x, y)
            }
            blobPath.close()

            drawPath(
                path = blobPath,
                brush = Brush.linearGradient(
                    colors = listOf(coreAccent, secondaryAccent, coreAccent.copy(alpha = 0.85f)),
                    start = Offset(center.x - baseRadius, center.y - baseRadius),
                    end = Offset(center.x + baseRadius, center.y + baseRadius),
                ),
            )

            // Deep glossy inner core for glassmorphic depth
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        surfaceColor.copy(alpha = 0.18f),
                        surfaceColor.copy(alpha = 0.72f),
                        coreAccent.copy(alpha = 0.45f),
                    ),
                    center = Offset(center.x - baseRadius * 0.22f, center.y - baseRadius * 0.22f),
                    radius = baseRadius * 0.96f,
                ),
                radius = baseRadius * 0.78f * breathe,
                center = center,
            )

            // Subtle waveform line inside core when listening or speaking
            if (mode == AiOrbMode.SPEAKING || mode == AiOrbMode.LISTENING || mode == AiOrbMode.THINKING) {
                val wavePath = Path()
                val waveWidth = baseRadius * 1.05f
                val startX = center.x - waveWidth / 2f
                val steps = 28
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val env = sin(t * PI).toFloat()
                    val amp = baseRadius * (0.14f + smoothRms * 0.22f) * env
                    val x = startX + t * waveWidth
                    val y = center.y + sin(t * 14f + phase * 2f) * amp
                    if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                }
                drawPath(
                    path = wavePath,
                    color = Color.White.copy(alpha = 0.90f),
                    style = Stroke(width = 4.2f),
                )
            }
        }
    }
}
