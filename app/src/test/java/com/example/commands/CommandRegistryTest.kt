package com.example.commands

import com.example.engine.CallIntentParser
import com.example.engine.MessageIntentParser
import com.example.data.model.ActionType
import org.junit.Assert.*
import org.junit.Test

class CommandRegistryTest {
    @Test fun allPublishedCallVariantsPreserveMultiwordContact() {
        for (variant in CommandRegistry.callVariants) {
            val phrase = variant.replace("{contacto}", "Ana María de la Cruz")
            val result = CallIntentParser.parse(phrase)
            assertNotNull(phrase, result)
            assertEquals(phrase, ActionType.LLAMADA_NORMAL, result!!.actionType)
            assertEquals(phrase, "Ana María de la Cruz", result.contactName)
        }
    }
    @Test fun ambiguousConditionalNegatedAndConversationalCallsDoNotExecute() {
        listOf("No llama a Patrick", "No llames a Patrick", "Si llama a Patrick", "Cuando llama a Patrick", "¿Puedes llamar a Patrick?",
            "Llama a Patrick y manda un mensaje", "Llama a Ana o Pedro", "Explícame cómo llamar a Patrick", "Llamamiento a Patrick", "Quiero llamar a Patrick luego abre WhatsApp")
            .forEach { assertNull(it, CallIntentParser.parse(it)) }
    }
    @Test fun namesWithParticlesAndTransportAreNotStripped() {
        assertEquals("mi mamá", CallIntentParser.parse("Llámale a mi mamá")!!.contactName)
        assertEquals("Ana de la Cruz", CallIntentParser.parse("Llama por WhatsApp a Ana de la Cruz")!!.contactName)
        assertEquals(ActionType.VIDEOLLAMAR, CallIntentParser.parse("Haz una videollamada a Patrick")!!.actionType)
        assertEquals(ActionType.LLAMADA_WHATSAPP, CallIntentParser.parse("Llama a Patrick por WhatsApp")!!.actionType)
    }
    @Test fun sendingMessageKeepsOriginalAccentsAndPunctuation() {
        val result = MessageIntentParser.parse("Envíale a Ana María con el texto ¡Sí, llego a las 8!")!!
        assertEquals("Ana María", result.contactName)
        assertEquals("¡Sí, llego a las 8!", result.text)
        assertEquals(ActionType.ENVIAR_MENSAJE, result.actionType)
    }
    @Test fun commandMentionInsideAQuestionIsNotAnAction() {
        assertNull(MessageIntentParser.parse("Explícame por qué alguien dice reproduce el audio de Pedro"))
        assertNull(CallIntentParser.parse("Me dijeron llama a Patrick"))
    }
    @Test fun registryNeverAdvertisesAnUnimplementedCommandAsAvailable() {
        val allRequirements = CommandRegistry.commands.flatMap { it.requirements }.toSet()
        CommandRegistry.commands.filterNot { it.implemented }.forEach {
            assertEquals("No implementado", CommandRegistry.status(it, allRequirements))
        }
        val call = CommandRegistry.commands.first { it.id == "call" }
        assertEquals("Requiere configuración", CommandRegistry.status(call, emptySet()))
        assertEquals("Disponible", CommandRegistry.status(call, allRequirements))
        assertEquals(CommandRegistry.commands.size, CommandRegistry.commands.map { it.id }.toSet().size)
        assertEquals(CommandRegistry.categories.toSet(), CommandRegistry.commands.map { it.category }.toSet())
    }
    @Test fun notesAndApplicationParametersPreserveOriginalText() {
        assertEquals("Mañana llevo café", CommandRegistry.utility("Anota que Mañana llevo café")!!.parameter)
        assertEquals("Calculadora", CommandRegistry.utility("Abre la aplicación Calculadora")!!.parameter)
        assertNull(CommandRegistry.utility("Quiero saber por qué abre Calculadora"))
    }
}
