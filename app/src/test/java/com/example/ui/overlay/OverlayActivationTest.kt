package com.example.ui.overlay

import com.example.ui.components.OrbVisualState
import org.junit.Assert.*
import org.junit.Test

class OverlayActivationTest {
    private class Window : OverlayWindow {
        var shows = 0; var hides = 0; val states = mutableListOf<OrbVisualState>(); var accepts = true
        override fun show(): Boolean { shows++; return accepts }
        override fun update(state: OrbVisualState, amplitude: Float) { states.add(state) }
        override fun hide() { hides++ }
    }
    @Test fun explicitWakeDisplaysOrbEvenBeforeEngineStateChanges() {
        assertEquals(OverlayPolicy.Decision.SHOW, OverlayPolicy.decide(false, true, true, false, true))
    }
    @Test fun permissionLockAndForegroundAreExplicit() {
        assertEquals(OverlayPolicy.Decision.PERMISSION_REQUIRED, OverlayPolicy.decide(false, false, true, true, true))
        assertEquals(OverlayPolicy.Decision.SCREEN_LOCKED, OverlayPolicy.decide(false, true, false, true, true))
        assertEquals(OverlayPolicy.Decision.APP_VISIBLE, OverlayPolicy.decide(true, true, true, true, true))
        assertEquals(OverlayPolicy.Decision.IDLE, OverlayPolicy.decide(false, true, true, false, false))
    }
    @Test fun transitionsKeepOneWindowAndFinallyRemoveIt() {
        val window = Window(); val controller = OverlayController(window)
        listOf(OrbVisualState.IDLE, OrbVisualState.SPEAKING, OrbVisualState.LISTENING, OrbVisualState.PROCESSING, OrbVisualState.SPEAKING).forEach {
            assertTrue(controller.render(OverlayPolicy.Decision.SHOW, it, 0.5f))
        }
        assertEquals(1, window.shows); assertEquals(5, window.states.size)
        controller.render(OverlayPolicy.Decision.IDLE, OrbVisualState.IDLE, 0f)
        controller.render(OverlayPolicy.Decision.IDLE, OrbVisualState.IDLE, 0f)
        assertEquals(1, window.hides); assertFalse(controller.attached)
    }
    @Test fun attachFailureDoesNotHotLoopAndCanRecoverOnNewWake() {
        val window = Window().apply { accepts = false }; val controller = OverlayController(window)
        repeat(20) { controller.render(OverlayPolicy.Decision.SHOW, OrbVisualState.LISTENING, 0f) }
        assertEquals(1, window.shows); assertTrue(controller.failed)
        window.accepts = true; controller.retry()
        assertTrue(controller.render(OverlayPolicy.Decision.SHOW, OrbVisualState.LISTENING, 0f))
        assertEquals(2, window.shows); assertFalse(controller.failed)
    }
}
