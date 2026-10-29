package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AssistantState
import com.example.ui.theme.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * ADIS Living Energy: una sola membrana energética continua.
 * La forma, la luz y el movimiento cambian suavemente según el estado.
 */
@Composable
fun AssistantOrb(
    state: AssistantState,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motion = rememberInfiniteTransition(label = "living_energy")
    val phase by motion.animateFloat(
        initialValue = 0f, targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(6800, easing = LinearEasing)),
        label = "fluid_phase"
    )
    val breath by motion.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "energy_breath"
    )
    val energyTarget = when (state) {
        AssistantState.IDLE -> 0.12f
        AssistantState.LISTENING -> 0.36f + amplitude.coerceIn(0f, 1f) * 0.60f
        AssistantState.THINKING -> 0.45f
        AssistantState.SPEAKING -> 0.66f + amplitude.coerceIn(0f, 1f) * 0.30f
    }
    val energy by animateFloatAsState(
        targetValue = energyTarget,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 85f),
        label = "energy_inertia"
    )
    val color = when (state) {
        AssistantState.IDLE -> ElectricPurple
        AssistantState.LISTENING -> NeonCyan
        AssistantState.THINKING -> ElectricPurple
        AssistantState.SPEAKING -> NeonCyanLight
    }
    val accent by animateColorAsState(color, tween(850), label = "energy_color")

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(220.dp).clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 110.dp),
                onClick = onClick
            ).testTag("assistant_orb"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension * (0.305f + breath * 0.009f)
                // Siri-inspired luminous flowing ribbons, never a solid filled blob.
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.13f), Color(0xFF143CFF).copy(alpha = 0.06f), Color.Transparent),
                        center = center, radius = radius * 1.8f
                    ), center = center, radius = radius * 1.8f
                )
                for (layer in 0..5) {
                    val ribbon = Path()
                    val shift = layer * 0.47f
                    val width = radius * (0.63f + layer * 0.065f)
                    for (i in 0..180) {
                        val a = i / 180f * (2f * PI).toFloat()
                        val warp = sin(a * 3f + phase + shift) * (0.09f + energy * 0.08f)
                        val r = width * (1f + warp)
                        val x = center.x + cos(a + phase * 0.11f + shift) * r
                        val y = center.y + sin(a + phase * 0.11f + shift) * r * (0.76f + sin(phase + shift) * 0.15f)
                        if (i == 0) ribbon.moveTo(x, y) else ribbon.lineTo(x, y)
                    }
                    ribbon.close()
                    val hue = when (layer % 3) {
                        0 -> Color(0xFF00DFFF)
                        1 -> Color(0xFFB43CFF)
                        else -> Color(0xFFFF65E6)
                    }
                    drawPath(ribbon, brush = Brush.linearGradient(
                        listOf(hue.copy(alpha = 0.04f), hue.copy(alpha = 0.80f),
                            Color(0xFF83F7FF).copy(alpha = 0.65f), hue.copy(alpha = 0.04f)),
                        start = Offset(center.x - radius, center.y - radius),
                        end = Offset(center.x + radius, center.y + radius)
                    ), style = Stroke(width = (2.5f + energy * 4f).dp.toPx()))
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.26f + breath * 0.08f),
                            Color(0xFF25E7FF).copy(alpha = 0.11f), Color.Transparent),
                        center = Offset(center.x - radius * 0.15f, center.y - radius * 0.20f),
                        radius = radius * 0.8f
                    ), center = center, radius = radius * 0.8f
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = when (state) {
                AssistantState.IDLE -> "Toca para hablar"
                AssistantState.LISTENING -> "Escuchando..."
                AssistantState.THINKING -> "Pensando..."
                AssistantState.SPEAKING -> "Hablando..."
            },
            color = when (state) {
                AssistantState.IDLE -> TextMuted
                AssistantState.LISTENING -> NeonCyan
                AssistantState.THINKING -> ElectricPurple
                AssistantState.SPEAKING -> NeonCyanLight
            },
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold
        )
    }
}
