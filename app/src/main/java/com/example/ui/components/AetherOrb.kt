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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class OrbVisualState {
    IDLE,
    WAKE_STANDBY,
    LISTENING,
    PROCESSING,
    SPEAKING
}

@Composable
fun AetherOrb(
    orbState: OrbVisualState,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 176.dp
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    val transition = rememberInfiniteTransition(label = "aether_orb_motion")

    val rotationAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbVisualState.PROCESSING -> 1800
                    OrbVisualState.LISTENING -> 3200
                    OrbVisualState.SPEAKING -> 2800
                    else -> 8000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_rotation"
    )

    val pulsePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbVisualState.LISTENING -> 900
                    OrbVisualState.SPEAKING -> 1100
                    OrbVisualState.PROCESSING -> 750
                    else -> 2400
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    val smoothRms by animateFloatAsState(
        targetValue = when (orbState) {
            OrbVisualState.LISTENING -> rmsLevel.coerceIn(0.15f, 1f)
            OrbVisualState.SPEAKING -> 0.45f + pulsePhase * 0.4f
            OrbVisualState.PROCESSING -> 0.35f
            OrbVisualState.WAKE_STANDBY -> 0.12f + pulsePhase * 0.08f
            OrbVisualState.IDLE -> 0.05f
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 320f),
        label = "rms_smooth"
    )

    val actionDesc = when (orbState) {
        OrbVisualState.LISTENING -> "Stop listening"
        OrbVisualState.SPEAKING -> "Interrupt assistant speech"
        OrbVisualState.PROCESSING -> "Assistant is thinking"
        OrbVisualState.WAKE_STANDBY -> "Wake word standby active, tap to speak now"
        OrbVisualState.IDLE -> "Tap to speak to Sam"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(orbSize)
            .clip(CircleShape)
            .testTag("aether_voice_orb")
            .semantics { contentDescription = actionDesc }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = primary),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = minOf(size.width, size.height)
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = minDim * 0.33f
            val dynamicRadius = baseRadius * (1f + smoothRms * 0.14f + pulsePhase * 0.05f)

            // 1. Outer ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.32f + smoothRms * 0.25f),
                        secondary.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.50f
                ),
                radius = minDim * 0.50f,
                center = center
            )

            // 2. Reactive radial sound-wave bars around perimeter
            val barCount = 32
            val innerRing = dynamicRadius + minDim * 0.03f
            for (i in 0 until barCount) {
                val angleDeg = (360f / barCount) * i + rotationAngle * 0.25f
                val rad = angleDeg * (PI / 180.0)
                val harmonic = abs(sin((i * 0.65f + pulsePhase * 6.28f).toDouble())).toFloat()
                val barLen = when (orbState) {
                    OrbVisualState.LISTENING, OrbVisualState.SPEAKING ->
                        minDim * (0.025f + smoothRms * 0.095f * harmonic)
                    OrbVisualState.PROCESSING ->
                        minDim * (0.02f + 0.045f * harmonic)
                    OrbVisualState.WAKE_STANDBY ->
                        minDim * (0.015f + 0.02f * harmonic)
                    OrbVisualState.IDLE -> minDim * 0.012f
                }
                val start = Offset(
                    x = center.x + (cos(rad) * innerRing).toFloat(),
                    y = center.y + (sin(rad) * innerRing).toFloat()
                )
                val end = Offset(
                    x = center.x + (cos(rad) * (innerRing + barLen)).toFloat(),
                    y = center.y + (sin(rad) * (innerRing + barLen)).toFloat()
                )
                val barColor = when {
                    i % 3 == 0 -> primary
                    i % 3 == 1 -> secondary
                    else -> tertiary
                }.copy(alpha = if (orbState == OrbVisualState.IDLE) 0.35f else 0.85f)

                drawLine(
                    color = barColor,
                    start = start,
                    end = end,
                    strokeWidth = minDim * 0.013f,
                    cap = StrokeCap.Round
                )
            }

            // 3. Rotating crystalline orbital arcs
            rotate(degrees = rotationAngle, pivot = center) {
                val arcRadius = dynamicRadius + minDim * 0.015f
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, primary, secondary, tertiary, Color.Transparent),
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = if (orbState == OrbVisualState.PROCESSING) 260f else 170f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(width = minDim * 0.022f, cap = StrokeCap.Round)
                )
            }

            rotate(degrees = -rotationAngle * 0.7f, pivot = center) {
                val arcRadius2 = dynamicRadius - minDim * 0.02f
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, tertiary, primary, Color.Transparent),
                        center = center
                    ),
                    startAngle = 120f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcRadius2, center.y - arcRadius2),
                    size = Size(arcRadius2 * 2f, arcRadius2 * 2f),
                    style = Stroke(width = minDim * 0.014f, cap = StrokeCap.Round)
                )
            }

            // 4. Core luminescent glass sphere
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.95f),
                        secondary.copy(alpha = 0.88f),
                        tertiary.copy(alpha = 0.75f)
                    ),
                    center = Offset(center.x - dynamicRadius * 0.25f, center.y - dynamicRadius * 0.25f),
                    radius = dynamicRadius * 1.35f
                ),
                radius = dynamicRadius * 0.86f,
                center = center
            )

            // 5. Specular glass highlight
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(center.x - dynamicRadius * 0.28f, center.y - dynamicRadius * 0.28f),
                    radius = dynamicRadius * 0.45f
                ),
                radius = dynamicRadius * 0.45f,
                center = Offset(center.x - dynamicRadius * 0.28f, center.y - dynamicRadius * 0.28f)
            )
        }

        val icon = when (orbState) {
            OrbVisualState.LISTENING -> Icons.Filled.GraphicEq
            OrbVisualState.SPEAKING -> Icons.Filled.VolumeUp
            OrbVisualState.PROCESSING -> Icons.Filled.Stop
            else -> Icons.Filled.Mic
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(34.dp)
        )
    }
}

@Composable
fun SoundWaveStrip(
    active: Boolean,
    rmsLevel: Float,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    val transition = rememberInfiniteTransition(label = "wave_strip")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Canvas(modifier = modifier) {
        val bars = 24
        val gap = size.width / (bars * 1.8f)
        val barWidth = (size.width - gap * (bars - 1)) / bars
        val amp = if (active) (0.35f + rmsLevel.coerceIn(0f, 1f) * 0.65f) else 0.12f

        for (i in 0 until bars) {
            val norm = (i.toFloat() / (bars - 1)) * 2f - 1f
            val envelope = 1f - norm * norm * 0.65f
            val wave = if (active) abs(sin(phase + i * 0.55f)) else 0.2f
            val barH = (size.height * (0.14f + 0.86f * amp * envelope * wave))
                .coerceAtLeast(size.height * 0.12f)
            val x = i * (barWidth + gap)
            val y = (size.height - barH) / 2f
            val color = when {
                i % 3 == 0 -> primary
                i % 3 == 1 -> secondary
                else -> tertiary
            }.copy(alpha = if (active) 0.92f else 0.3f)

            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
