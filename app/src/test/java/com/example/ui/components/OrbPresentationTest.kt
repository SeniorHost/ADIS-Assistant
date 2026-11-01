package com.example.ui.components

import org.junit.Assert.*
import org.junit.Test

class OrbPresentationTest {
    @Test fun labelsTrackListeningProcessingAndPlaybackRatherThanMicrophoneAmplitude() {
        assertEquals("Escuchando…", OrbPresentation.label(OrbVisualState.LISTENING))
        assertEquals("Pensando…", OrbPresentation.label(OrbVisualState.PROCESSING))
        assertEquals("Hablando…", OrbPresentation.label(OrbVisualState.SPEAKING))
    }
    @Test fun bothOrbsGrowModeratelyAndFitNarrowScreens() {
        assertEquals(270f / 220f, OrbPresentation.sizeDp(400f, false) / 220f, .001f)
        assertEquals(118f / 96f, OrbPresentation.sizeDp(400f, true) / 96f, .001f)
        assertTrue(OrbPresentation.sizeDp(200f, false) < 200f)
        assertTrue(OrbPresentation.sizeDp(120f, true) < 120f)
    }
    @Test fun speechWithoutAmplitudeStillHasAnAnimatedPlaybackStateAndFiniteMotion() {
        assertTrue(OrbMotion.forState(OrbVisualState.SPEAKING, 0f).speed > 0f)
        assertTrue(OrbMotion.forState(OrbVisualState.SPEAKING, 1f).deformation > OrbMotion.forState(OrbVisualState.SPEAKING, 0f).deformation)
        assertTrue(OrbMotion.forState(OrbVisualState.IDLE, 0f).frameDelayMs > OrbMotion.forState(OrbVisualState.LISTENING, 0f).frameDelayMs)
    }
}
