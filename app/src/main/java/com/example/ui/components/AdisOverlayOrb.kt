package com.example.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AssistantState

@Composable
fun AdisOverlayOrb(state: AssistantState, amplitude: Float, onClick: () -> Unit, modifier: Modifier = Modifier, error: Boolean = false) {
    EnergyOrb(OrbMotion.state(state, error), amplitude, onClick, modifier.size(96.dp).testTag("overlay_orb"))
}
