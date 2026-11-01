package com.example.voice

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import com.example.service.WakeWordForegroundService
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class OfflineInputRecoveryTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private class Capture : OfflineCommandInput {
        var autoReady = true; var ready: (() -> Unit)? = null
        var starts = 0; var stops = 0; var text: ((String) -> Unit)? = null; var failure: ((String) -> Unit)? = null
        override fun start(onText: (String) -> Unit, onError: (String) -> Unit, onReady: () -> Unit): Boolean {
            starts++; text = onText; failure = onError; ready = onReady; if (autoReady) onReady(); return true
        }
        override fun stop() { stops++ }
    }
    @Test fun microphoneOwnershipAndLateCallbacksCannotDuplicateCommands() {
        val capture = Capture(); val voice = AdisVoiceManager(app, capture); var commands = 0
        voice.onSpeechRecognized = { commands++ }
        voice.startListening(); shadowOf(Looper.getMainLooper()).idle()
        voice.startListening(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, capture.starts)
        val stale = capture.text!!
        voice.stopListening()
        stale("Abre WhatsApp"); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, commands); assertFalse(voice.isListening.value)
        voice.startListening(); shadowOf(Looper.getMainLooper()).idle()
        capture.text!!("Abre WhatsApp"); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, commands); assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        voice.destroy()
    }
    @Test fun stoppedCaptureReportsActualErrorAndCanStartAgain() {
        val capture = Capture(); val voice = AdisVoiceManager(app, capture); var errors = 0
        voice.onSpeechError = { errors++ }
        voice.startListening(); shadowOf(Looper.getMainLooper()).idle()
        capture.failure!!("Android detuvo el servicio")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, errors); assertFalse(voice.isListening.value)
        voice.startListening(); shadowOf(Looper.getMainLooper()).idle()
        assertTrue(voice.isListening.value); assertEquals(2, capture.starts)
        voice.destroy()
    }
    @Test fun missingModelIsAnOfflineDiagnosticNotACloudFallback() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        var error = ""
        assertFalse(ServiceCommandInput(app).start({ fail("No debe fabricar un comando") }, { error = it }))
        assertTrue(error.contains("modelo Vosk")); assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
    }
    @Test fun foregroundStartRejectionIsVisibleAndDoesNotClaimRunning() {
        val rejecting = object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent): ComponentName? { throw SecurityException("must-not-expose") }
        }
        assertFalse(WakeWordForegroundService.startService(rejecting))
        assertTrue(WakeWordForegroundService.lastErrorCode.value.contains("Abre ADIS"))
        assertFalse(WakeWordForegroundService.lastErrorCode.value.contains("must-not-expose"))
    }
    @Test fun stopAndRecreateServiceClearsRunningStateAndDoesNotDuplicate() {
        val first = Robolectric.buildService(WakeWordForegroundService::class.java).create()
        first.get().onStartCommand(Intent().setAction(WakeWordForegroundService.ACTION_START), 0, 1)
        assertTrue(WakeWordForegroundService.isServiceRunning.value)
        first.get().onStartCommand(Intent().setAction(WakeWordForegroundService.ACTION_START), 0, 2)
        first.destroy()
        assertFalse(WakeWordForegroundService.isServiceRunning.value)
        val second = Robolectric.buildService(WakeWordForegroundService::class.java).create()
        second.get().onStartCommand(Intent().setAction(WakeWordForegroundService.ACTION_STOP), 0, 1)
        assertFalse(WakeWordForegroundService.isServiceRunning.value)
        second.destroy()
    }
    @Test fun loadingTimeDoesNotConsumeTheActualListeningDeadline() {
        val capture = Capture().apply { autoReady = false }
        val voice = AdisVoiceManager(app, capture); var errors = 0
        voice.onSpeechError = { errors++ }
        voice.startListening(); shadowOf(Looper.getMainLooper()).idle()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(6))
        capture.ready!!(); shadowOf(Looper.getMainLooper()).idle()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(7))
        assertTrue(voice.isListening.value); assertEquals(0, errors)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertFalse(voice.isListening.value); assertEquals(1, errors)
        voice.destroy()
    }
    @Test fun recognizedOfflineTextTraversesTheLocalResolverWithoutAProvider() {
        val capture = Capture(); val voice = AdisVoiceManager(app, capture)
        val actions = mutableListOf<com.example.local.LocalCommand>(); var provider = 0
        val boundary = com.example.local.LocalQueryBoundary(com.example.local.LocalCommandCoordinator(com.example.local.LocalActionExecutor {
            actions.add(it); com.example.local.LocalOutcome("Solicitud Android")
        }))
        voice.onSpeechRecognized = { text -> kotlinx.coroutines.runBlocking { boundary.dispatch(text, {}, { provider++ }) } }
        voice.startListening(); shadowOf(Looper.getMainLooper()).idle()
        capture.text!!("Oye ADIS llama a Ana María de la Cruz"); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, actions.size); assertEquals("Ana María de la Cruz", actions.single().parameter)
        assertEquals(0, provider); assertFalse(voice.isListening.value)
        voice.destroy()
    }

    @Test fun realEndpointingSourceIsNotCutByTheLegacyEightSecondTimer() {
        var deliver: ((String) -> Unit)? = null
        val source = object : OfflineCommandInput {
            override val ownsEndpointing = true
            override fun start(onText: (String) -> Unit, onError: (String) -> Unit, onReady: () -> Unit): Boolean {
                deliver = onText; onReady(); return true
            }
            override fun stop() { }
        }
        val voice = AdisVoiceManager(app, source); var text = ""; var errors = 0
        voice.onSpeechRecognized = { text = it }; voice.onSpeechError = { errors++ }
        voice.startListening(); shadowOf(Looper.getMainLooper()).idle()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(20))
        assertTrue(voice.isListening.value); assertEquals(0, errors)
        deliver!!("llama a Ana María de la Cruz"); shadowOf(Looper.getMainLooper()).idle()
        assertEquals("llama a Ana María de la Cruz", text); assertFalse(voice.isListening.value)
        voice.destroy()
    }

}
