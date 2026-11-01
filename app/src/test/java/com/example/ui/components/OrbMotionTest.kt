package com.example.ui.components

import com.example.data.model.AssistantState
import org.junit.Assert.*
import org.junit.Test

class OrbMotionTest {
    @Test fun mapsEveryEngineStateAndErrorTakesPriority() {
        val expected = listOf(OrbVisualState.IDLE, OrbVisualState.LISTENING, OrbVisualState.PROCESSING, OrbVisualState.SPEAKING)
        AssistantState.entries.forEachIndexed { index, state ->
            assertEquals(expected[index], OrbMotion.state(state, false))
            assertEquals(OrbVisualState.ERROR, OrbMotion.state(state, true))
        }
    }
    @Test fun voiceTimingAmplitudeDeformsSpeakingAndListening() {
        listOf(OrbVisualState.SPEAKING, OrbVisualState.LISTENING).forEach {
            assertTrue(OrbMotion.forState(it, 1f).deformation > OrbMotion.forState(it, 0f).deformation)
        }
        assertEquals(OrbMotion.forState(OrbVisualState.IDLE, 0f), OrbMotion.forState(OrbVisualState.IDLE, 1f))
    }
    @Test fun invalidAmplitudesAreBoundedAndFrameRateRemainsCapped() {
        OrbVisualState.entries.forEach { state ->
            assertEquals(OrbMotion.forState(state, 0f), OrbMotion.forState(state, Float.NaN))
            assertEquals(OrbMotion.forState(state, 1f), OrbMotion.forState(state, 100f))
            assertTrue(OrbMotion.forState(state, 0f).frameDelayMs >= 33)
        }
        assertTrue(OrbMotion.forState(OrbVisualState.IDLE, 0f).frameDelayMs >= 66)
    }
}
