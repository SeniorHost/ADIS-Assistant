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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AssistantState
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonCyanLight
import com.example.ui.theme.NeonPink
import com.example.ui.theme.TextPrimary

@Composable
fun AdisOverlayOrb(
    state: AssistantState,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "overlay_orb_anim")

    val idlePulse by infiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "overlay_pulse"
    )

    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "overlay_rotation"
    )

    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "overlay_wave"
    )

    Column(
        modifier = modifier.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(180.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                )
                .testTag("overlay_orb"),
            contentAlignment = Alignment.Center
        ) {
            val currentAmplitude = amplitude
            val pulse = idlePulse
            val rot = rotationAngle
            val phase = wavePhase

            Canvas(
                modifier = Modifier.size(180.dp)
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val baseRadius = size.width * 0.28f
                val amp = currentAmplitude

                when (state) {
                    AssistantState.IDLE, AssistantState.LISTENING -> {
                        val reactiveRadius = baseRadius * (1.0f + amp * 0.5f) * (if (state == AssistantState.IDLE) pulse else 1f)

                        if (state == AssistantState.LISTENING) {
                            val r1 = reactiveRadius + (phase * 35.dp.toPx())
                            val a1 = (1f - phase).coerceIn(0f, 1f) * 0.7f
                            drawCircle(
                                color = NeonCyan.copy(alpha = a1),
                                radius = r1,
                                center = center,
                                style = Stroke(width = 2.5.dp.toPx())
                            )
                        }

                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    NeonCyan.copy(alpha = 0.45f),
                                    ElectricPurple.copy(alpha = 0.2f),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = reactiveRadius * 1.8f
                            ),
                            radius = reactiveRadius * 1.8f,
                            center = center
                        )

                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White, NeonCyan, ElectricPurple),
                                center = center,
                                radius = reactiveRadius
                            ),
                            radius = reactiveRadius,
                            center = center
                        )
                    }

                    AssistantState.THINKING -> {
                        val thinkRadius = baseRadius * 0.95f

                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(ElectricPurple.copy(alpha = 0.5f), NeonPink.copy(alpha = 0.2f), Color.Transparent),
                                center = center,
                                radius = thinkRadius * 1.8f
                            ),
                            radius = thinkRadius * 1.8f,
                            center = center
                        )

                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White, ElectricPurple, Color(0xFF1E1035)),
                                center = center,
                                radius = thinkRadius
                            ),
                            radius = thinkRadius,
                            center = center
                        )

                        rotate(rot, pivot = center) {
                            drawCircle(
                                brush = Brush.sweepGradient(
                                    colors = listOf(NeonCyan, Color.Transparent, NeonPink, Color.Transparent),
                                    center = center
                                ),
                                radius = thinkRadius * 1.25f,
                                center = center,
                                style = Stroke(width = 2.5.dp.toPx())
                            )
                        }
                    }

                    AssistantState.SPEAKING -> {
                        val speakRadius = baseRadius * (0.95f + pulse * 0.1f)

                        for (i in 1..2) {
                            val ringPhase = ((phase + (i * 0.5f)) % 1f)
                            val ringRadius = speakRadius + ringPhase * 28.dp.toPx()
                            val alpha = (1f - ringPhase) * 0.6f
                            drawCircle(
                                color = NeonCyanLight.copy(alpha = alpha),
                                radius = ringRadius,
                                center = center,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }

                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White, NeonCyan, ElectricPurple),
                                center = center,
                                radius = speakRadius
                            ),
                            radius = speakRadius,
                            center = center
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        val labelText = when (state) {
            AssistantState.IDLE -> "Adis Activo"
            AssistantState.LISTENING -> "Escuchando..."
            AssistantState.THINKING -> "Pensando..."
            AssistantState.SPEAKING -> "Hablando..."
        }

        Text(
            text = labelText,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.6f),
                    offset = Offset(0f, 2f),
                    blurRadius = 8f
                )
            )
        )
    }
}
