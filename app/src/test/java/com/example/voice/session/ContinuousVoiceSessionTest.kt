package com.example.voice.session

import com.example.util.WakeWordMatcher
import org.junit.Assert.*
import org.junit.Test

class ContinuousVoiceSessionTest {
    private fun voiced(session: ContinuousVoiceSession, start: Long = 0) {
        (start..start + 500 step 100).forEach { session.frame(it, 0.04f) }
    }
    @Test fun isolatedWakeWaitsForEndpointAndRequestsDimeOnlyAfterward() {
        val s = ContinuousVoiceSession(VoiceSettings()); voiced(s)
        assertEquals(ContinuousVoiceSession.Event.WakeConfirmed, s.transcript("oye adis", true, 600, .95f))
        assertFalse(s.shouldFinalize(1000)); assertTrue(s.shouldFinalize(1800))
        assertEquals(ContinuousVoiceSession.Event.Completed(null, true), s.finish())
        assertNull(s.finish())
    }
    @Test fun stablePartialShowsOrbWithoutCompletingOrLosingFollowingWords() {
        val s = ContinuousVoiceSession(VoiceSettings()); voiced(s)
        assertNull(s.transcript("oye adis", false, 600))
        assertEquals(ContinuousVoiceSession.Event.WakeConfirmed, s.transcript("oye adis llama a Ana María de la Cruz", false, 1000))
        s.frame(1100, .04f)
        s.transcript("oye adis llama a Ana María de la Cruz", true, 1300, .96f)
        assertEquals(ContinuousVoiceSession.Event.Completed("llama a Ana María de la Cruz", false), s.finish())
    }
    @Test fun continuousPriorityCommandsPreserveTheirFirstWord() {
        listOf("abre WhatsApp", "llama a Patrick", "enciende la linterna", "que hora es", "y baja el volumen").forEach { command ->
            val s = ContinuousVoiceSession(VoiceSettings()); voiced(s)
            assertEquals(ContinuousVoiceSession.Event.WakeConfirmed, s.transcript("Oye ADIS, $command", true, 600, .98f))
            assertEquals(command, (s.finish() as ContinuousVoiceSession.Event.Completed).command)
        }
    }
    @Test fun voskSegmentsAfterTheWakeAreJoinedWithoutDroppingContactWords() {
        val s = ContinuousVoiceSession(VoiceSettings()); voiced(s)
        s.transcript("oye adis llama a Ana", true, 600, .96f)
        s.frame(800, .03f); s.transcript("María de la Cruz", false, 900)
        s.transcript("María de la Cruz", true, 1000)
        assertEquals("llama a Ana María de la Cruz", (s.finish() as ContinuousVoiceSession.Event.Completed).command)
    }
    @Test fun noiseAndShortImpulsesCannotConfirmWake() {
        val s = ContinuousVoiceSession(VoiceSettings())
        (0L..1000 step 100).forEach { s.frame(it, .001f) }
        assertNull(s.transcript("oye adis", true, 1100, 1f)); assertFalse(s.active)
        val impulse = ContinuousVoiceSession(VoiceSettings()); impulse.frame(0, .03f); impulse.frame(50, .03f)
        assertNull(impulse.transcript("oye adis", true, 100, 1f))
    }
    @Test fun lowConfidenceAndEmbeddedWakeAreRejected() {
        val s = ContinuousVoiceSession(VoiceSettings()); voiced(s)
        assertNull(s.transcript("oye adis", true, 600, .30f))
        val embedded = ContinuousVoiceSession(VoiceSettings()); voiced(embedded)
        assertNull(embedded.transcript("dijo oye adis abre WhatsApp", true, 600, .99f))
    }
    @Test fun nonCanonicalAliasesRequireFinalWordConfidence() {
        val s = ContinuousVoiceSession(VoiceSettings()); voiced(s)
        assertNull(s.transcript("oye adios", false, 600))
        assertNull(s.transcript("oye adios", false, 1100))
        assertEquals(ContinuousVoiceSession.Event.WakeConfirmed, s.transcript("oye adios", true, 1200, .98f))
    }
    @Test fun strictRejectsAliasesAcceptedByHighSensitivity() {
        val strict = ContinuousVoiceSession(VoiceSettings(sensitivity = WakeWordMatcher.Sensitivity.STRICT)); voiced(strict)
        assertNull(strict.transcript("oye adios", true, 600, .99f))
        val broad = ContinuousVoiceSession(VoiceSettings(sensitivity = WakeWordMatcher.Sensitivity.BROAD)); voiced(broad)
        assertEquals(ContinuousVoiceSession.Event.WakeConfirmed, broad.transcript("oye adios", true, 600, .99f))
    }
    @Test fun liveSensitivityActuallyChangesTheAcousticGate() {
        val s = ContinuousVoiceSession(VoiceSettings(sensitivity = WakeWordMatcher.Sensitivity.STRICT, noiseRms = .01f))
        (0L..500 step 100).forEach { s.frame(it, .025f) }
        assertNull(s.transcript("oye adis", false, 600))
        s.updateSettings(VoiceSettings(sensitivity = WakeWordMatcher.Sensitivity.BROAD, noiseRms = .01f))
        (700L..1200 step 100).forEach { s.frame(it, .025f) }
        assertEquals(ContinuousVoiceSession.Event.WakeConfirmed, s.transcript("oye adis", true, 1300, .99f))
    }
    @Test fun initialSilenceDoesNotCutLongSpeechAndPausesCanContinue() {
        val s = ContinuousVoiceSession(VoiceSettings(), commandOnly = true)
        s.frame(0, 0f); assertNull(s.frame(7000, .03f)); s.transcript("manda un mensaje a Ana", false, 7000)
        assertNull(s.frame(10000, .03f)); assertFalse(s.shouldFinalize(11000))
        s.frame(11100, .03f); s.transcript("manda un mensaje a Ana María que llegaré mañana", true, 11200)
        assertFalse(s.shouldFinalize(12000)); assertTrue(s.shouldFinalize(12300))
        assertEquals("manda un mensaje a Ana María que llegaré mañana", (s.finish() as ContinuousVoiceSession.Event.Completed).command)
    }
    @Test fun silenceAndMaximumHaveDistinctOutcomesAndNeverExecuteTruncatedSpeech() {
        val silent = ContinuousVoiceSession(VoiceSettings(), true)
        silent.frame(0, 0f); assertEquals(ContinuousVoiceSession.Event.InitialSilence, silent.frame(8000, 0f))
        val long = ContinuousVoiceSession(VoiceSettings(maxSpeechMs = 15000), true)
        voiced(long); long.transcript("manda un mensaje", false, 600)
        assertEquals(ContinuousVoiceSession.Event.TooLong, long.frame(15100, .04f)); assertNull(long.finish())
    }
    @Test fun settingsChangeDoesNotInterruptAnActiveUtteranceAndResetAppliesIt() {
        val s = ContinuousVoiceSession(VoiceSettings(), true); voiced(s)
        s.transcript("abre WhatsApp", true, 600)
        s.updateSettings(VoiceSettings(endSilenceMs = 700))
        assertFalse(s.shouldFinalize(1300)); assertTrue(s.shouldFinalize(1800))
        s.reset(); voiced(s, 2000); s.transcript("abre WhatsApp", true, 2600)
        assertTrue(s.shouldFinalize(3200))
    }
    @Test fun ambientAudioBeforeWakeDoesNotConsumeCommandMaximum() {
        val s = ContinuousVoiceSession(VoiceSettings(maxSpeechMs = 15000)); voiced(s)
        s.frame(50000, .04f)
        assertEquals(ContinuousVoiceSession.Event.WakeConfirmed, s.transcript("oye adis abre WhatsApp", true, 50100, .99f))
        assertNull(s.poll(50200)); assertFalse(s.shouldFinalize(50200))
    }
    @Test fun revisedFinalWakeCannotExecuteAfterAPromisingPartial() {
        val s = ContinuousVoiceSession(VoiceSettings()); voiced(s)
        s.transcript("oye adis", false, 600)
        assertEquals(ContinuousVoiceSession.Event.WakeConfirmed, s.transcript("oye adis abre WhatsApp", false, 1000))
        s.transcript("hoy abrí WhatsApp", true, 1200, .99f)
        assertEquals(ContinuousVoiceSession.Event.UncertainWake, s.finish())
    }
    @Test fun lowFinalWakeConfidenceRevokesAnEarlierPartialWithoutExecuting() {
        val s = ContinuousVoiceSession(VoiceSettings()); voiced(s)
        s.transcript("oye adis", false, 600); s.transcript("oye adis abre WhatsApp", false, 1000)
        s.transcript("oye adis abre WhatsApp", true, 1200, .30f)
        assertEquals(ContinuousVoiceSession.Event.UncertainWake, s.finish())
    }
    @Test fun laterCommandSegmentConfidenceCannotOverwriteTheActualWakeConfidence() {
        val s = ContinuousVoiceSession(VoiceSettings()); voiced(s)
        s.transcript("oye adis", true, 600, .99f)
        s.frame(800, .04f); s.transcript("abre WhatsApp", true, 900, .20f)
        assertEquals(ContinuousVoiceSession.Event.Completed("abre WhatsApp", false), s.finish())
    }

}
