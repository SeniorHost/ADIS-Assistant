package com.example.voice.session

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class VoskTranscriptParserTest {
    @Test fun actualWordConfidenceIncludesOnlyWakeWordsAndPreservesTheCommand() {
        val (text, confidence) = VoskTranscriptParser.parse("""{"text":"oye adis llama a Ana María","result":[{"word":"oye","conf":0.9},{"word":"adis","conf":0.98},{"word":"llama","conf":0.1}]}""")
        assertEquals("oye adis llama a Ana María", text); assertEquals(.94f, confidence!!, .001f)
    }
    @Test fun alternativeScoresAreNeverMisrepresentedAsWordConfidence() {
        val (text, confidence) = VoskTranscriptParser.parse("""{"alternatives":[{"text":"oye adis","confidence":221.9}]}""")
        assertEquals("oye adis", text); assertNull(confidence)
    }
    @Test fun partialsMissingAndInvalidConfidenceStayUnavailable() {
        assertEquals("oye adis", VoskTranscriptParser.parse("""{"partial":"oye adis"}""").first)
        assertNull(VoskTranscriptParser.parse("""{"partial":"oye adis"}""").second)
        assertNull(VoskTranscriptParser.parse("""{"text":"oye adis","result":[{"conf":0.9},{"conf":9}]}""").second)
        assertEquals("", VoskTranscriptParser.parse("not json").first)
    }
    @Test fun splitWakeUsesAllThreeAvailableWordConfidences() {
        val (_, confidence) = VoskTranscriptParser.parse("""{"text":"oye a dis abre WhatsApp","result":[{"conf":0.8},{"conf":0.9},{"conf":1.0},{"conf":0.1}]}""")
        assertEquals(.9f, confidence!!, .001f)
    }
}
