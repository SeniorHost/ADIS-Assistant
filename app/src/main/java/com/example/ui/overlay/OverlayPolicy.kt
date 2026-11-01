package com.example.ui.overlay

import com.example.ui.components.OrbVisualState

object OverlayPolicy {
    enum class Decision { SHOW, APP_VISIBLE, PERMISSION_REQUIRED, SCREEN_LOCKED, IDLE }
    fun decide(appVisible: Boolean, permission: Boolean, unlocked: Boolean, active: Boolean, wakeRequested: Boolean): Decision = when {
        appVisible -> Decision.APP_VISIBLE
        !permission -> Decision.PERMISSION_REQUIRED
        !unlocked -> Decision.SCREEN_LOCKED
        active || wakeRequested -> Decision.SHOW
        else -> Decision.IDLE
    }
}

interface OverlayWindow {
    fun show(): Boolean
    fun update(state: OrbVisualState, amplitude: Float)
    fun hide()
}

/** Explicit ownership and a failed-attach latch prevent duplicate windows and hot retry loops. */
class OverlayController(private val window: OverlayWindow) {
    var attached = false; private set
    var failed = false; private set
    fun retry() { failed = false }
    fun render(decision: OverlayPolicy.Decision, state: OrbVisualState, amplitude: Float): Boolean {
        if (decision != OverlayPolicy.Decision.SHOW) {
            if (attached) window.hide()
            attached = false
            return false
        }
        if (!attached && !failed) { attached = window.show(); failed = !attached }
        if (attached) window.update(state, amplitude)
        return attached
    }
}
