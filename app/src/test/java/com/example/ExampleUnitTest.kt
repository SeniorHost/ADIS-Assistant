package com.example

import com.example.data.api.GeminiManager
import com.example.data.model.ActionType
import com.example.data.model.IntentType
import com.example.util.WakeWordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    private val geminiManager = GeminiManager()

    @Test
    fun testWakeWordOnlyDetection() {
        val result = geminiManager.classifyLocally("Oye Adis")
        assertEquals(IntentType.SOLO_ACTIVACION, result.tipo)
        assertEquals(ActionType.NINGUNA, result.accion)
    }

    @Test
    fun testSendMessageClassification() {
        val result = geminiManager.classifyLocally("Oye Adis, manda un mensaje a Juan y dile que llego tarde")
        assertEquals(IntentType.COMANDO, result.tipo)
        assertEquals(ActionType.ENVIAR_MENSAJE, result.accion)
        assertEquals("Juan", result.contacto)
        assertNotNull(result.mensaje)
    }

    @Test
    fun testCallClassification() {
        val result = geminiManager.classifyLocally("Llama a Pedro")
        assertEquals(IntentType.COMANDO, result.tipo)
        assertEquals(ActionType.LLAMADA_NORMAL, result.accion)
        assertEquals("Pedro", result.contacto)
    }

    @Test
    fun testVideoCallClassification() {
        val result = geminiManager.classifyLocally("Haz una videollamada a Carlos")
        assertEquals(IntentType.COMANDO, result.tipo)
        assertEquals(ActionType.VIDEOLLAMAR, result.accion)
        assertEquals("Carlos", result.contacto)
    }

    @Test
    fun testReadMessagesClassification() {
        val result = geminiManager.classifyLocally("Lee mis mensajes de WhatsApp")
        assertEquals(IntentType.COMANDO, result.tipo)
        assertEquals(ActionType.LEER_MENSAJES, result.accion)
    }

    @Test
    fun testWakeWordMatcherVariants() {
        val variants = listOf(
            "oye adis",
            "oye adiós",
            "oye a dis",
            "hoy adis",
            "oye adiz",
            "oye atis",
            "oye ardis",
            "¡Oye Adís!",
            "Oye adis?",
            "hola adis",
            "hey adis",
            "ok adis"
        )

        for (variant in variants) {
            val match = WakeWordMatcher.match(variant, WakeWordMatcher.Sensitivity.NORMAL)
            assertTrue("Debería coincidir con '$variant'", match.matched)
        }
    }

    @Test
    fun testWakeWordMatcherRejectsUnprefixedAdios() {
        // "adiós" o "adis" dicho solo o en otra conversación no debe activar
        assertFalse(WakeWordMatcher.match("adiós", WakeWordMatcher.Sensitivity.NORMAL).matched)
        assertFalse(WakeWordMatcher.match("hasta luego adiós", WakeWordMatcher.Sensitivity.NORMAL).matched)
        assertFalse(WakeWordMatcher.match("muchas gracias adiós amigos", WakeWordMatcher.Sensitivity.NORMAL).matched)
        assertFalse(WakeWordMatcher.match("adis", WakeWordMatcher.Sensitivity.NORMAL).matched)
    }

    @Test
    fun testWakeWordMatcherWithCommand() {
        val phrase = "Oye Adis manda un mensaje a Juan y dile hola"
        val match = WakeWordMatcher.match(phrase, WakeWordMatcher.Sensitivity.NORMAL)
        assertTrue(match.matched)
        assertFalse(match.isJustActivation)
        assertNotNull(match.remainingCommand)
        assertEquals("manda un mensaje a Juan y dile hola".lowercase(), match.remainingCommand!!.lowercase())
    }
}
