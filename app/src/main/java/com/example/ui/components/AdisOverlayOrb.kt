package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AssistantState

@Composable
fun AdisOverlayOrb(state: AssistantState, amplitude: Float, onClick: () -> Unit, modifier: Modifier = Modifier, error: Boolean = false) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val size = OrbPresentation.sizeDp(maxWidth.value, true)
        AndroidView(factory = { OrbPanelView(it, size) }, modifier = Modifier.size((size + 30).dp, (size + 40).dp).testTag("overlay_orb"), update = {
            it.setOrbSizeDp(size); it.update(OrbMotion.state(state, error), amplitude); it.setOrbClickListener(onClick)
        })
    }
}
