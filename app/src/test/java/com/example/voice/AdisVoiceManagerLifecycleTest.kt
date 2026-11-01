package com.example.voice

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.speech.RecognitionService
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class AdisVoiceManagerLifecycleTest {
    private lateinit var voice: AdisVoiceManager
    private var errors = 0

    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        voice = AdisVoiceManager(context, object : OfflineCommandInput {
            override fun start(onText: (String) -> Unit, onError: (String) -> Unit, onReady: () -> Unit): Boolean { onReady(); return true }
            override fun stop() { }
        })
        voice.onSpeechError = { errors++ }
        shadowOf(Looper.getMainLooper()).idle()
        voice.startListening()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(voice.isListening.value)
    }

    @After fun cleanup() { voice.destroy() }

    @Test fun noiseAndPartialSpeechCannotRemoveDeadline() {
        voice.onBeginningOfSpeech()
        voice.onRmsChanged(10f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(9))
        assertFalse(voice.isListening.value)
        assertEquals(1, errors)
    }

    @Test fun endOfSpeechWaitsForResultButStillHasDeadline() {
        voice.onEndOfSpeech()
        assertTrue(voice.isListening.value)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(9))
        assertFalse(voice.isListening.value)
        assertEquals(1, errors)
    }

    @Test fun repeatedStartCannotExtendExistingSession() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        voice.startListening()
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertFalse(voice.isListening.value)
        assertEquals(1, errors)
    }
}
