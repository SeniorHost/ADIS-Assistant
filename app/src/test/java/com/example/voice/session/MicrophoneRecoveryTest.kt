package com.example.voice.session

import org.junit.Assert.*
import org.junit.Test

class MicrophoneRecoveryTest {
    @Test fun repeatedFailuresStopInsteadOfLoopingForever() {
        val recovery = MicrophoneRecovery()
        assertEquals(listOf(800L, 1500L, 3000L, 3000L, 3000L, null), List(6) { recovery.failed() })
    }
    @Test fun startingCaptureDoesNotResetFailureBudgetButSustainedAudioDoes() {
        val recovery = MicrophoneRecovery(); recovery.failed(); recovery.audio(100)
        recovery.audio(200); assertEquals(1500L, recovery.failed())
        recovery.audio(1000); recovery.audio(11000)
        assertEquals(800L, recovery.failed())
    }
    @Test fun explicitRestartCanRecoverAfterBudgetIsExhausted() {
        val recovery = MicrophoneRecovery(); repeat(6) { recovery.failed() }
        recovery.reset(); assertEquals(800L, recovery.failed())
    }
}
