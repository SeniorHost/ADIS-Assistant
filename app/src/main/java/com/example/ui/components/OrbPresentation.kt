package com.example.ui.components

object OrbPresentation {
    fun label(state: OrbVisualState): String = when (state) {
        OrbVisualState.IDLE -> "ADIS en espera"
        OrbVisualState.LISTENING -> "Escuchando…"
        OrbVisualState.PROCESSING -> "Pensando…"
        OrbVisualState.SPEAKING -> "Hablando…"
        OrbVisualState.ERROR -> "Revisa ADIS"
    }
    fun sizeDp(availableWidth: Float, floating: Boolean): Float = minOf(if (floating) 118f else 270f, availableWidth * if (floating) 0.65f else 0.85f).coerceAtLeast(48f)
}
