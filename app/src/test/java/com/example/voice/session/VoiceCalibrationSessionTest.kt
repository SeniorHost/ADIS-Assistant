package com.example.voice.session

import com.example.util.WakeWordMatcher
import org.junit.Assert.*
import org.junit.Test

class VoiceCalibrationSessionTest {
    private fun noise(s: VoiceCalibrationSession) {
        s.prepare(0); s.ready(100)
        (100L..4100 step 100).forEach { s.frame(it, .002f) }
        assertEquals(CalibrationStage.PROMPT, s.snapshot.stage)
    }
    private fun repetitions(s: VoiceCalibrationSession, confidence: Float? = .95f) {
        repeat(5) { i ->
            val now = 5000L + i * 2000
            s.beginRepetition(now); s.frame(now + 100, .04f)
            s.transcript(now + 900, "oye adis", confidence)
        }
    }
    @Test fun actualNoiseAndFiveRepetitionsProduceRecommendationWithoutStoringText() {
        val s = VoiceCalibrationSession(); noise(s); repetitions(s); s.tick(17900)
        assertEquals(CalibrationStage.COMPLETE, s.snapshot.stage)
        assertEquals(5, s.snapshot.recognized); assertEquals(.002f, s.snapshot.noiseRms!!, .00001f)
        assertEquals(WakeWordMatcher.Sensitivity.NORMAL, s.snapshot.recommendation)
        assertEquals(.95f, s.snapshot.meanConfidence!!, .001f)
        assertFalse(s.snapshot.toString().contains("oye adis"))
    }
    @Test fun absentWordConfidenceIsReportedAsUnavailable() {
        val s = VoiceCalibrationSession(); noise(s); repetitions(s, null); s.tick(17900)
        assertNull(s.snapshot.meanConfidence); assertNotNull(s.snapshot.recommendation)
    }
    @Test fun falseWakesObservedDuringQuietPeriodRecommendConservative() {
        val s = VoiceCalibrationSession(); noise(s); repetitions(s)
        s.transcript(14500, "oye adis", .99f); s.tick(17900)
        assertEquals(1, s.snapshot.falseWakes); assertEquals(WakeWordMatcher.Sensitivity.STRICT, s.snapshot.recommendation)
    }
    @Test fun poorRecognitionConfidenceDoesNotRecommendMoreSensitivity() {
        val s = VoiceCalibrationSession(); noise(s); repetitions(s, .2f); s.tick(17900)
        assertNull(s.snapshot.recommendation)
    }
    @Test fun missingMicrophoneFramesAndPreparationHaveFiniteErrors() {
        val s = VoiceCalibrationSession(); s.prepare(0); s.tick(15001)
        assertEquals(CalibrationStage.ERROR, s.snapshot.stage)
        s.prepare(0); s.ready(0); s.tick(4000)
        assertEquals(CalibrationStage.ERROR, s.snapshot.stage)
    }
    @Test fun repetitionsTimeOutAndResetClearsAllStatistics() {
        val s = VoiceCalibrationSession(); noise(s); s.beginRepetition(5000); s.tick(13000)
        assertEquals(1, s.snapshot.attempts); assertEquals(0, s.snapshot.recognized)
        s.reset(); assertEquals(CalibrationSnapshot(), s.snapshot); assertFalse(s.running)
    }
    @Test fun unrelatedCommandsCannotCountAsSuccessfulWakeCalibration() {
        val s = VoiceCalibrationSession(); noise(s); s.beginRepetition(5000)
        s.transcript(6000, "oye adis abre WhatsApp", .99f)
        assertEquals(0, s.snapshot.recognized)
    }
}
