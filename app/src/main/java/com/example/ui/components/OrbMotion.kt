package com.example.ui.components

import com.example.data.model.AssistantState

enum class OrbVisualState { IDLE, LISTENING, PROCESSING, SPEAKING, ERROR }

data class OrbMotion(val speed: Float, val deformation: Float, val frameDelayMs: Long) {
    companion object {
        fun state(state: AssistantState, error: Boolean): OrbVisualState = if (error) OrbVisualState.ERROR else when (state) {
            AssistantState.IDLE -> OrbVisualState.IDLE
            AssistantState.LISTENING -> OrbVisualState.LISTENING
            AssistantState.THINKING -> OrbVisualState.PROCESSING
            AssistantState.SPEAKING -> OrbVisualState.SPEAKING
        }
        fun forState(state: OrbVisualState, amplitude: Float): OrbMotion {
            val level = if (amplitude.isFinite()) amplitude.coerceIn(0f, 1f) else 0f
            return when (state) {
                OrbVisualState.IDLE -> OrbMotion(0.28f, 0.05f, 66L)
                OrbVisualState.LISTENING -> OrbMotion(0.65f, 0.10f + level * 0.12f, 33L)
                OrbVisualState.PROCESSING -> OrbMotion(1.05f, 0.13f, 33L)
                OrbVisualState.SPEAKING -> OrbMotion(0.7f, 0.07f + level * 0.20f, 33L)
                OrbVisualState.ERROR -> OrbMotion(0.25f, 0.035f, 66L)
            }
        }
    }
}
