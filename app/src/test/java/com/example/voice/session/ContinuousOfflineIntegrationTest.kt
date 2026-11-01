package com.example.voice.session

import com.example.local.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Real endpointing -> real offline resolver/coordinator. Android actions are a permission/result port. */
class ContinuousOfflineIntegrationTest {
    @Test fun continuousWakeCommandsReachExistingLocalActionsWithZeroProviderCalls() = runBlocking {
        val executed = mutableListOf<LocalCommand>(); var providerCalls = 0
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(LocalActionExecutor {
            executed.add(it); LocalOutcome("Solicitud Android verificada por el ejecutor de prueba")
        }))
        listOf("abre WhatsApp", "llama a Ana María de la Cruz", "enciende la linterna").forEach { command ->
            val capture = ContinuousVoiceSession(VoiceSettings())
            (0L..600 step 100).forEach { capture.frame(it, .04f) }
            assertEquals(ContinuousVoiceSession.Event.WakeConfirmed, capture.transcript("oye adis $command", true, 700, .98f))
            val event = capture.finish() as ContinuousVoiceSession.Event.Completed
            assertFalse(event.isolatedWake)
            boundary.dispatch(event.command!!, {}, { providerCalls++ })
        }
        assertEquals(3, executed.size); assertEquals("Ana María de la Cruz", executed[1].parameter)
        assertEquals(0, providerCalls)
    }
    @Test fun shortNoiseImpulseCannotKeepSilentManualSessionOpenIndefinitely() {
        val s = ContinuousVoiceSession(VoiceSettings(), true)
        s.frame(0, 0f); s.frame(100, .1f)
        assertEquals(ContinuousVoiceSession.Event.InitialSilence, s.frame(8000, 0f))
        assertNull(s.finish())
    }
}
