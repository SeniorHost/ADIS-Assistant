package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AssistantState
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonCyanLight
import com.example.ui.theme.NeonPink
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AssistantOrb(
    state: AssistantState,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb_animations")

    // Animación suave de respiración para IDLE
    val idlePulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idle_pulse"
    )

    // Rotación continua para THINKING y SPEAKING
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    // Pulso rápido de ondas para LISTENING y SPEAKING
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(220.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, radius = 110.dp),
                    onClick = onClick
                )
                .testTag("assistant_orb"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val baseRadius = size.width * 0.32f

                when (state) {
                    AssistantState.IDLE -> {
                        // Ondas sutiles exteriores
                        val pulseRadius = baseRadius * idlePulse
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    NeonCyan.copy(alpha = 0.12f),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = pulseRadius * 1.5f
                            ),
                            radius = pulseRadius * 1.5f,
                            center = center
                        )

                        // Anillo decorativo fino
                        drawCircle(
                            color = ElectricPurple.copy(alpha = 0.35f),
                            radius = pulseRadius * 1.15f,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )

                        // Esfera central brillante
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    NeonCyan.copy(alpha = 0.95f),
                                    ElectricPurple.copy(alpha = 0.75f),
                                    Color(0xFF0F172A)
                                ),
                                center = center,
                                radius = pulseRadius
                            ),
                            radius = pulseRadius,
                            center = center
                        )

                        // Núcleo de luz
                        drawCircle(
                            color = Color.White.copy(alpha = 0.7f),
                            radius = pulseRadius * 0.28f,
                            center = center
                        )
                    }

                    AssistantState.LISTENING -> {
                        // Reacción de radio al volumen de voz
                        val reactiveRadius = baseRadius * (1.05f + amplitude * 0.45f)

                        // Ondas de choque expansivas
                        val ripple1 = reactiveRadius + (wavePhase * 45.dp.toPx())
                        val rippleAlpha1 = (1f - wavePhase).coerceIn(0f, 1f) * 0.6f
                        drawCircle(
                            color = NeonCyan.copy(alpha = rippleAlpha1),
                            radius = ripple1,
                            center = center,
                            style = Stroke(width = 3.dp.toPx())
                        )

                        val ripple2 = reactiveRadius + (((wavePhase + 0.5f) % 1f) * 45.dp.toPx())
                        val rippleAlpha2 = (1f - ((wavePhase + 0.5f) % 1f)).coerceIn(0f, 1f) * 0.5f
                        drawCircle(
                            color = NeonPink.copy(alpha = rippleAlpha2),
                            radius = ripple2,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )

                        // Halo brillante
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    NeonCyan.copy(alpha = 0.5f),
                                    NeonPink.copy(alpha = 0.2f),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = reactiveRadius * 1.6f
                            ),
                            radius = reactiveRadius * 1.6f,
                            center = center
                        )

                        // Esfera central con alta energía
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White,
                                    NeonCyan,
                                    NeonPink
                                ),
                                center = center,
                                radius = reactiveRadius
                            ),
                            radius = reactiveRadius,
                            center = center
                        )
                    }

                    AssistantState.THINKING -> {
                        // Remolino cósmico de procesamiento
                        val thinkRadius = baseRadius * 0.95f

                        // Resplandor pulsante
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    ElectricPurple.copy(alpha = 0.4f),
                                    NeonPink.copy(alpha = 0.2f),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = thinkRadius * 1.7f
                            ),
                            radius = thinkRadius * 1.7f,
                            center = center
                        )

                        // Núcleo central
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White,
                                    ElectricPurple,
                                    Color(0xFF1E1035)
                                ),
                                center = center,
                                radius = thinkRadius
                            ),
                            radius = thinkRadius,
                            center = center
                        )

                        // Anillo orbital rotante 1
                        rotate(rotationAngle, pivot = center) {
                            drawCircle(
                                brush = Brush.sweepGradient(
                                    colors = listOf(
                                        NeonCyan,
                                        Color.Transparent,
                                        NeonPink,
                                        Color.Transparent
                                    ),
                                    center = center
                                ),
                                radius = thinkRadius * 1.25f,
                                center = center,
                                style = Stroke(width = 3.dp.toPx())
                            )

                            // Partícula satélite
                            val particleOffset = Offset(
                                center.x + (thinkRadius * 1.25f) * cos(0f),
                                center.y + (thinkRadius * 1.25f) * sin(0f)
                            )
                            drawCircle(
                                color = NeonCyan,
                                radius = 4.dp.toPx(),
                                center = particleOffset
                            )
                        }

                        // Anillo orbital inverso 2
                        rotate(-rotationAngle * 1.5f, pivot = center) {
                            drawCircle(
                                brush = Brush.sweepGradient(
                                    colors = listOf(
                                        ElectricPurple,
                                        Color.Transparent,
                                        NeonCyan,
                                        Color.Transparent
                                    ),
                                    center = center
                                ),
                                radius = thinkRadius * 1.45f,
                                center = center,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                    }

                    AssistantState.SPEAKING -> {
                        // Ondas vocales rítmicas
                        val speakRadius = baseRadius * (0.95f + idlePulse * 0.12f)

                        // 3 anillos de ondas sonoras ondulantes
                        for (i in 1..3) {
                            val ringPhase = ((wavePhase + (i * 0.33f)) % 1f)
                            val ringRadius = speakRadius + ringPhase * 38.dp.toPx()
                            val alpha = (1f - ringPhase) * 0.45f
                            val ringColor = if (i % 2 == 0) NeonCyan else ElectricPurple

                            drawCircle(
                                color = ringColor.copy(alpha = alpha),
                                radius = ringRadius,
                                center = center,
                                style = Stroke(width = 2.5.dp.toPx())
                            )
                        }

                        // Esfera central
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White,
                                    NeonCyan,
                                    ElectricPurple
                                ),
                                center = center,
                                radius = speakRadius
                            ),
                            radius = speakRadius,
                            center = center
                        )

                        // Ondas transversales pequeñas
                        rotate(rotationAngle * 0.6f, pivot = center) {
                            val numSegments = 12
                            for (j in 0 until numSegments) {
                                val angleRad = (j * (2 * PI / numSegments)).toFloat()
                                val waveLen = (8.dp.toPx()) * (1f + sin(angleRad * 3 + rotationAngle * 0.05f))
                                val p1 = Offset(
                                    center.x + (speakRadius + 4.dp.toPx()) * cos(angleRad),
                                    center.y + (speakRadius + 4.dp.toPx()) * sin(angleRad)
                                )
                                val p2 = Offset(
                                    center.x + (speakRadius + 4.dp.toPx() + waveLen) * cos(angleRad),
                                    center.y + (speakRadius + 4.dp.toPx() + waveLen) * sin(angleRad)
                                )
                                drawLine(
                                    color = NeonCyanLight.copy(alpha = 0.8f),
                                    start = p1,
                                    end = p2,
                                    strokeWidth = 2.dp.toPx()
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Etiqueta de estado
        val statusText = when (state) {
            AssistantState.IDLE -> "Toca para hablar"
            AssistantState.LISTENING -> "Escuchando..."
            AssistantState.THINKING -> "Pensando..."
            AssistantState.SPEAKING -> "Hablando..."
        }

        val statusColor = when (state) {
            AssistantState.IDLE -> TextMuted
            AssistantState.LISTENING -> NeonCyan
            AssistantState.THINKING -> ElectricPurple
            AssistantState.SPEAKING -> NeonCyanLight
        }

        Text(
            text = statusText,
            color = statusColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
