package com.example.local

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent

class LocalPipelineTest {
    @Test fun everyPhoneVariantIsLocalAndPreservesContact() = runBlocking {
        val executed = mutableListOf<LocalCommand>(); var providerCalls = 0
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(LocalActionExecutor { executed.add(it); LocalOutcome("Solicitud aceptada") }))
        listOf("Llama a Ana María de la Cruz.", "Marca a Ana María de la Cruz.", "Haz una llamada a Ana María de la Cruz.", "Quiero llamar a Ana María de la Cruz.")
            .forEach { boundary.dispatch(it, {}, { providerCalls++ }) }
        assertEquals(0, providerCalls); assertEquals(4, executed.size)
        assertTrue(executed.all { it.action == LocalAction.CALL && it.parameter == "Ana María de la Cruz" })
    }
    @Test fun whatsappAppIsNeverPendingMessages() = runBlocking {
        val seen = mutableListOf<LocalCommand>(); var legacyPendingCalls = 0
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(LocalActionExecutor { seen.add(it); LocalOutcome("Solicitud") }))
        listOf("Abre WhatsApp", "Inicia WhatsApp", "Abre Instagram", "Abre la cámara", "Abre Ajustes").forEach {
            boundary.dispatch(it, {}, { legacyPendingCalls++ })
        }
        assertEquals(0, legacyPendingCalls)
        assertEquals(5, seen.size); assertTrue(seen.all { it.action == LocalAction.OPEN_APP })
        assertEquals(LocalResolution.NotLocal, LocalCommandResolver.resolve("Lee mis mensajes"))
        assertEquals(LocalResolution.NotLocal, LocalCommandResolver.resolve("Abre el chat de Ana María"))
    }
    @Test fun localExecutionDoesNotNeedNetworkOrProviderEvenWhenActionsFail() = runBlocking {
        var provider = 0; var actions = 0; val outputs = mutableListOf<LocalOutcome>()
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(LocalActionExecutor { actions++; LocalOutcome("Permiso no concedido") }))
        listOf("Enciende la linterna", "Apaga la linterna", "Sube el volumen", "Baja el volumen", "Corta la llamada", "Manda un SMS a Patrick", "Envía un mensaje de texto a Patrick", "Pon una alarma a las 7").forEach {
            boundary.dispatch(it, { result -> outputs.add(result) }, { provider++; error("Internet y Gemini desactivados") })
        }
        assertEquals(0, provider); assertEquals(8, actions)
        assertTrue(outputs.all { !it.verified && it.message == "Permiso no concedido" })
    }
    @Test fun ambiguousAndIncompleteLocalOrdersAskWithoutCallingAnything() = runBlocking {
        var actions = 0; var provider = 0
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(LocalActionExecutor { actions++; LocalOutcome("mal") }))
        listOf("No llama a Patrick", "Si llama a Patrick", "Llama a Patrick y abre WhatsApp", "Llama", "Pon una alarma", "Manda un SMS", "Activa el wifi").forEach {
            boundary.dispatch(it, { outcome -> assertFalse(outcome.verified) }, { provider++ })
        }
        assertEquals(0, actions); assertEquals(0, provider)
    }
    @Test fun alarmTomorrowAsksTimeAndKeepsTomorrowForFollowup() = runBlocking {
        val executed = mutableListOf<LocalCommand>()
        val coordinator = LocalCommandCoordinator(LocalActionExecutor { executed.add(it); LocalOutcome("Verifica en Reloj", needsInteraction = true) })
        assertTrue(coordinator.handle("Programa una alarma para mañana")!!.message.contains("hora"))
        assertTrue(executed.isEmpty())
        coordinator.handle("A las siete y media")
        assertEquals(7, executed.single().hour); assertEquals(30, executed.single().minute); assertTrue(executed.single().tomorrow)
    }
    @Test fun alarmVariantsAndInvalidTimes() {
        for (text in listOf("Pon una alarma a las 7", "Despiértame a las siete")) {
            val result = LocalCommandResolver.resolve(text) as LocalResolution.Execute
            assertEquals(7, result.command.hour)
        }
        assertTrue(LocalCommandResolver.resolve("Pon una alarma a las 27") is LocalResolution.Clarify)
        val pm = LocalCommandResolver.resolve("Pon una alarma a las siete de la tarde") as LocalResolution.Execute
        assertEquals(19, pm.command.hour)
    }
    @Test fun smsTextAndNameKeepAccents() {
        val result = LocalCommandResolver.resolve("Envía un mensaje de texto a Ana María de la Cruz diciendo Sí, llego a las ocho") as LocalResolution.Execute
        assertEquals("Ana María de la Cruz", result.command.parameter)
        assertEquals("Sí, llego a las ocho", result.command.text)
        assertEquals(LocalAction.SMS, result.command.action)
    }
    @Test fun externalQuestionRemainsExternalButNeverExecutesAnAction() = runBlocking {
        var actions = 0; var external = 0
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(LocalActionExecutor { actions++; LocalOutcome("mal") }))
        boundary.dispatch("Cuándo fue el último terremoto en Chile", {}, { external++ })
        assertEquals(0, actions); assertEquals(1, external)
    }
    @Test fun executorFailureIsConsumedLocallyInsteadOfLeakingToGemini() = runBlocking {
        var provider = 0
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(LocalActionExecutor { throw SecurityException("private-detail") }))
        boundary.dispatch("Abre WhatsApp", { assertFalse(it.verified); assertFalse(it.message.contains("private-detail")) }, { provider++ })
        assertEquals(0, provider)
    }
    @Test fun contactClarificationRemainsLocalAcrossTurns() = runBlocking {
        var calls = 0; var provider = 0
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(LocalActionExecutor { command ->
            calls++
            if (calls == 1) LocalOutcome("Varios contactos", clarifyContact = command)
            else { assertEquals("Patrick Pérez", command.parameter); LocalOutcome("Solicitud Android") }
        }))
        boundary.dispatch("Llama a Patrick", {}, { provider++ })
        boundary.dispatch("Patrick Pérez", {}, { provider++ })
        assertEquals(2, calls); assertEquals(0, provider)
    }

    @Test fun waitingForExternalResponseDoesNotSerializeOrBlockLocalActions() = kotlinx.coroutines.test.runTest {
        val pending = kotlinx.coroutines.CompletableDeferred<Unit>()
        var actions = 0
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(LocalActionExecutor { actions++; LocalOutcome("Local") }))
        val remote = launch {
            boundary.dispatch("Cuándo fue el último terremoto en Chile", {}, { pending.await() })
        }
        runCurrent()
        boundary.dispatch("Abre WhatsApp", {}, { error("No debe consultar Gemini") })
        assertEquals(1, actions); assertFalse(remote.isCompleted)
        pending.complete(Unit); remote.join()
    }

}
