package com.example

import com.example.data.model.ActionType
import com.example.engine.CallIntentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CallIntentParserTest {

    @Test
    fun testParseCalls() {
        val cases = listOf(
            // Normal Call
            "llama a Juan" to (ActionType.LLAMADA_NORMAL to "Juan"),
            "llamar a Juan" to (ActionType.LLAMADA_NORMAL to "Juan"),
            "llámale a mi mamá" to (ActionType.LLAMADA_NORMAL to "mi mamá"),
            "marca a Rosa" to (ActionType.LLAMADA_NORMAL to "Rosa"),
            "telefonea a Carlos" to (ActionType.LLAMADA_NORMAL to "Carlos"),
            "llama" to (ActionType.LLAMADA_NORMAL to null),
            "por favor llama a Ana María" to (ActionType.LLAMADA_NORMAL to "Ana María"),

            // WhatsApp Call
            "llama por whatsapp a Juan Pérez" to (ActionType.LLAMADA_WHATSAPP to "Juan Pérez"),
            "llama a Juan Pérez por whatsapp" to (ActionType.LLAMADA_WHATSAPP to "Juan Pérez"),
            "hazle una llamada de whatsapp a Camila" to (ActionType.LLAMADA_WHATSAPP to "Camila"),
            "llama a Juan por guasap" to (ActionType.LLAMADA_WHATSAPP to "Juan"),

            // Video Call
            "haz una videollamada a Pedro" to (ActionType.VIDEOLLAMAR to "Pedro"),
            "hazle una videollamada a Pedro" to (ActionType.VIDEOLLAMAR to "Pedro"),
            "videollama a Pedro por whatsapp" to (ActionType.VIDEOLLAMAR to "Pedro"),
            "llama por video a Pedro" to (ActionType.VIDEOLLAMAR to "Pedro"),

            // Negative cases
            "cómo te llamas" to null,
            "llámame Javi" to null,
            "me llamo Pedro" to null,
            "qué hora es" to null,
            "manda un mensaje a Juan" to null
        )

        for ((phrase, expected) in cases) {
            val result = CallIntentParser.parse(phrase)
            if (expected == null) {
                assertNull("Frase '$phrase' no debería ser una llamada", result)
            } else {
                assertNotNull("Frase '$phrase' debería ser una llamada", result)
                assertEquals("Tipo de llamada incorrecto para '$phrase'", expected.first, result?.actionType)
                assertEquals("Contacto incorrecto para '$phrase'", expected.second, result?.contactName)
            }
        }
    }
}
