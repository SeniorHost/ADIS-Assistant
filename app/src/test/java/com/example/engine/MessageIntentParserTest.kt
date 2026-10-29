package com.example.engine

import com.example.data.model.ActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MessageIntentParserTest {

    @Test
    fun testParseMessagesAndAudios() {
        val cases = listOf(
            // Grupo A: Leer mensajes
            "léeme el mensaje de Carolina" to (ActionType.LEER_MENSAJES to "Carolina"),
            "qué dice Marta" to (ActionType.LEER_MENSAJES to "Marta"),
            "qué me escribió Nicolás" to (ActionType.LEER_MENSAJES to "Nicolás"),
            "tengo mensajes" to (ActionType.LEER_MENSAJES to null),
            "quién me escribió" to (ActionType.LEER_MENSAJES to null),
            "lee los mensajes de Juan" to (ActionType.LEER_MENSAJES to "Juan"),
            "revisa mis mensajes" to (ActionType.LEER_MENSAJES to null),
            "mensajes pendientes" to (ActionType.LEER_MENSAJES to null),
            "qué me mandó Pedro" to (ActionType.LEER_MENSAJES to "Pedro"),
            "cuéntame qué me puso Sofía" to (ActionType.LEER_MENSAJES to "Sofía"),

            // Grupo B: Abrir chat
            "abre el chat de Juan Pérez" to (ActionType.ABRIR_CHAT to "Juan Pérez"),
            "abre el chat con Juan" to (ActionType.ABRIR_CHAT to "Juan"),
            "muéstrame el chat de María" to (ActionType.ABRIR_CHAT to "María"),
            "abre el whatsapp de Carlos" to (ActionType.ABRIR_CHAT to "Carlos"),
            "ve al chat de Ana" to (ActionType.ABRIR_CHAT to "Ana"),

            // Grupo C: Reproducir audio
            "reproduce el audio de Paola" to (ActionType.REPRODUCIR_AUDIO to "Paola"),
            "pon el audio de Marta" to (ActionType.REPRODUCIR_AUDIO to "Marta"),
            "dale play al audio de Marta" to (ActionType.REPRODUCIR_AUDIO to "Marta"),
            "tengo audios" to (ActionType.REPRODUCIR_AUDIO to null),
            "pon el último audio" to (ActionType.REPRODUCIR_AUDIO to null),

            // Grupo D: Transcribir audio
            "qué dice el audio que mandó Carolina" to (ActionType.TRANSCRIBIR_AUDIO to "Carolina"),
            "transcribe el audio de Juan" to (ActionType.TRANSCRIBIR_AUDIO to "Juan"),
            "resúmeme el audio de Nicolás" to (ActionType.TRANSCRIBIR_AUDIO to "Nicolás"),
            "de qué trata el audio de Pedro" to (ActionType.TRANSCRIBIR_AUDIO to "Pedro"),

            // Grupo E: Responder mensaje
            "responde a Marta que llego en 10 minutos" to (ActionType.RESPONDER_MENSAJE to "Marta"),
            "contéstale a Juan que voy en camino" to (ActionType.RESPONDER_MENSAJE to "Juan")
        )

        for ((phrase, expected) in cases) {
            val result = MessageIntentParser.parse(phrase)
            assertNotNull("Frase '$phrase' debería retornar un intent válido", result)
            assertEquals("ActionType incorrecto para '$phrase'", expected.first, result?.actionType)
            if (expected.second != null) {
                assertEquals("Contacto incorrecto para '$phrase'", expected.second, result?.contactName)
            }
        }
    }
}
