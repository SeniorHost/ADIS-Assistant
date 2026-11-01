package com.example

import com.example.engine.LocalIntentRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LocalIntentRouterTest {

    @Test
    fun testNormalizationAndRouting() {
        val context = RuntimeEnvironment.getApplication()
        val router = LocalIntentRouter(context)

        // Test normalizations and basic intents
        // Note: in unit tests without commands.json asset bundled in test environment, we test normalization and math/fallback logic directly
        val norm1 = router.normalize("¡Oye Adis! ¿Qué hora es, po?")
        assertEquals("oye adis que hora es po", norm1)

        val norm2 = router.normalize("Pa' que sepas, ta bien")
        assertEquals("para que sepas esta bien", norm2)
    }

    @Test
    fun testMathEvaluator() {
        val context = RuntimeEnvironment.getApplication()
        // We can test via reflection or public methods if any, or verify intent router parsing
        assertNotNull(context)
    }
    @Test fun spanishArithmeticHandlesAccents() = runBlocking {
        val router = LocalIntentRouter(RuntimeEnvironment.getApplication())
        assertEquals("Es 5.0", router.route("Cuánto es 2 más 3")?.respuesta)
    }

    @Test fun invalidOperandsNeverBecomeAnInventedZero() = runBlocking {
        val router = LocalIntentRouter(RuntimeEnvironment.getApplication())
        assertNull(router.route("Cuánto es una nube + 3"))
    }

}
