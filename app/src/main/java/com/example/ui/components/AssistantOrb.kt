package com.example.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AssistantState

@Composable
fun AssistantOrb(state: AssistantState, amplitude: Float, onClick: () -> Unit, modifier: Modifier = Modifier, error: Boolean = false) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val size = OrbPresentation.sizeDp(maxWidth.value, false)
        AndroidView(factory = { OrbPanelView(it, size) }, modifier = Modifier.width(size.dp).height((size + 40).dp).testTag("assistant_orb"), update = {
            it.setOrbSizeDp(size); it.update(OrbMotion.state(state, error), amplitude); it.setOrbClickListener(onClick)
        })
    }
}
