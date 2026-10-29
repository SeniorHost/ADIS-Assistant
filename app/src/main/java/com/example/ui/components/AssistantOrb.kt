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
                val contour = Path()
                val points = 144
                for (i in 0..points) {
                    val angle = (i.toFloat() / points) * (2f * PI).toFloat()
                    // Ondas superpuestas de baja frecuencia: una sola silueta orgánica.
                    val slow = sin(angle * 3f + phase) * 0.026f
                    val fluid = sin(angle * 5f - phase * 1.32f) * 0.019f
                    val voice = sin(angle * 7f + phase * 2.1f) * (0.006f + energy * 0.057f)
                    val r = radius * (1f + slow + fluid + voice)
                    val x = center.x + cos(angle) * r
                    val y = center.y + sin(angle) * r
                    if (i == 0) contour.moveTo(x, y) else contour.lineTo(x, y)
                }
                contour.close()
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.15f), ElectricPurple.copy(alpha = 0.08f), Color.Transparent),
                        center = center, radius = radius * 1.65f
                    ), center = center, radius = radius * 1.65f
                )
                drawPath(
                    path = contour,
                    brush = Brush.radialGradient(
                        0.0f to Color(0xFFD9FAFF).copy(alpha = 0.58f),
                        0.19f to NeonCyan.copy(alpha = 0.58f),
                        0.49f to accent.copy(alpha = 0.45f),
                        0.79f to ElectricPurple.copy(alpha = 0.31f),
                        1f to Color(0xFF17112F).copy(alpha = 0.12f),
                        center = Offset(center.x - radius * 0.22f, center.y - radius * 0.25f),
                        radius = radius * 1.62f
                    )
                )
                drawPath(contour, color = accent.copy(alpha = 0.31f), style = Stroke(width = 1.8.dp.toPx()))
                // Corrientes internas que se desplazan sin crear anillos rígidos.
                for (layer in 0..2) {
                    val current = Path()
                    for (i in 0..90) {
                        val a = i / 90f * (2f * PI).toFloat()
                        val rr = radius * (0.40f + layer * 0.17f + sin(a * 4f + phase + layer) * 0.045f)
                        val x = center.x + cos(a) * rr
                        val y = center.y + sin(a) * rr * 0.83f
                        if (i == 0) current.moveTo(x, y) else current.lineTo(x, y)
                    }
                    current.close()
                    drawPath(current, color = Color.White.copy(alpha = 0.14f + energy * 0.13f), style = Stroke(width = (1.3f + layer * 0.35f).dp.toPx()))
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.23f + breath * 0.10f), NeonCyan.copy(alpha = 0.12f), Color.Transparent),
                        center = Offset(center.x - radius * 0.19f, center.y - radius * 0.23f),
                        radius = radius * 0.66f
                    ), center = center, radius = radius * 0.70f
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
