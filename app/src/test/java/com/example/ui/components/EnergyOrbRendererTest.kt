package com.example.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], shadows = [])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class EnergyOrbRendererTest {
    @Test fun transparentFilamentsRenderAndRespondToSpeechTiming() {
        val view = EnergyOrbView(ApplicationProvider.getApplicationContext())
        view.layout(0, 0, 220, 220)
        view.setAnimating(false)
        fun pixels(): IntArray {
            val bitmap = Bitmap.createBitmap(220, 220, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            return IntArray(220 * 220).also { bitmap.getPixels(it, 0, 220, 0, 0, 220, 220); bitmap.recycle() }
        }
        val idle = pixels()
        assertEquals(0, idle[0])
        assertTrue(idle.count { it != 0 } > 500)
        assertTrue(android.graphics.Color.alpha(idle[110 * 220 + 110]) > 150)
        assertNotEquals(idle[110 * 220 + 110], idle[90 * 220 + 90])
        view.state = OrbVisualState.SPEAKING; view.amplitude = 1f
        ShadowSystemClock.advanceBy(Duration.ofMillis(100))
        val speaking = pixels()
        assertFalse(idle.contentEquals(speaking))
    }
}
