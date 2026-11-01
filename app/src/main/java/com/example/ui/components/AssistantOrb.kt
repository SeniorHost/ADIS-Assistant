package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AssistantState

@Composable
fun AssistantOrb(state: AssistantState, amplitude: Float, onClick: () -> Unit, modifier: Modifier = Modifier, error: Boolean = false) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        EnergyOrb(OrbMotion.state(state, error), amplitude, onClick, Modifier.size(220.dp).testTag("assistant_orb"))
        Text(if (error) "Revisa el mensaje de ADIS" else when (state) {
            AssistantState.IDLE -> "Toca para hablar"
            AssistantState.LISTENING -> "Escuchando…"
            AssistantState.THINKING -> "Procesando…"
            AssistantState.SPEAKING -> "Hablando…"
        })
    }
}
