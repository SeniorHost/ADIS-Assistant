package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WhatsAppMessageClassifierTest {

    @Test
    fun testAnalyzeContent() {
        // Voice notes
        val res1 = WhatsAppMessageClassifier.analyzeContent("🎤 0:12")
        assertTrue(res1.isVoiceNote)
        assertEquals(12, res1.durationSec)
        assertEquals("audio de 12s", res1.mappedText)

        val res2 = WhatsAppMessageClassifier.analyzeContent("Mensaje de voz (0:30)")
        assertTrue(res2.isVoiceNote)
        assertEquals(30, res2.durationSec)

        val res3 = WhatsAppMessageClassifier.analyzeContent("Audio")
        assertTrue(res3.isVoiceNote)

        // Non-voice with time (negative case: "nos vemos a las 10:30" should NOT be voice note)
        val res4 = WhatsAppMessageClassifier.analyzeContent("nos vemos a las 10:30")
        assertFalse(res4.isVoiceNote)
        assertEquals(0, res4.durationSec)
        assertEquals("nos vemos a las 10:30", res4.mappedText)

        // Photos / stickers / text
        val res5 = WhatsAppMessageClassifier.analyzeContent("📷 Foto")
        assertFalse(res5.isVoiceNote)
        assertEquals("te mandó una foto", res5.mappedText)

        val res6 = WhatsAppMessageClassifier.analyzeContent("Hola, ¿cómo estás?")
        assertFalse(res6.isVoiceNote)
        assertEquals("Hola, ¿cómo estás?", res6.mappedText)
    }
}
