package com.example.voice.session

import com.example.util.WakeWordMatchResult
import com.example.util.WakeWordMatcher

/** Ephemeral text only. One recognizer continues through wake and command; no partial-trigger microphone handoff. */
class ContinuousVoiceSession(
    settings: VoiceSettings,
    private val commandOnly: Boolean = false,
    private val matcher: (String, WakeWordMatcher.Sensitivity) -> WakeWordMatchResult = WakeWordMatcher::match
) {
    sealed interface Event {
        data object WakeConfirmed : Event
        data class Completed(val command: String?, val isolatedWake: Boolean) : Event
        data object InitialSilence : Event
        data object TooLong : Event
        data object UncertainWake : Event
    }
    private var settings = settings.bounded()
    private var pendingSettings: VoiceSettings? = null
    private var startedAt: Long? = null
    private var firstSpeech: Long? = null
    private var lastVoice: Long? = null
    private var voicedMs = 0L
    private var previousFrame: Long? = null
    private var completed = false
    private var wakeConfirmed = false
    private var stablePrefix = ""
    private var stableSince = 0L
    private var finalText = ""
    private var partial = ""
    private var confidence: Float? = null
    private var wakeConfidence: Float? = null

    val active get() = commandOnly || wakeConfirmed
    fun updateSettings(value: VoiceSettings) { if (active) pendingSettings = value else settings = value.bounded() }
    fun frame(now: Long, rms: Float): Event? {
        if (completed) return null
        if (startedAt == null) startedAt = now
        val delta = previousFrame?.let { (now - it).coerceIn(0, 256) } ?: 0L
        previousFrame = now
        if (rms.isFinite() && rms >= settings.voiceThreshold) {
            if (firstSpeech == null) firstSpeech = now
            lastVoice = now; voicedMs += delta
        }
        return poll(now)
    }
    fun transcript(text: String, final: Boolean, now: Long, confidence: Float? = null): Event? {
        if (completed || text.isBlank()) return null
        this.confidence = confidence?.takeIf { it.isFinite() && it in 0f..1f }
        if (final && finalText.isBlank() && !commandOnly) wakeConfidence = this.confidence
        if (final) {
            finalText = if (finalText.isBlank()) text.trim() else "$finalText ${text.trim()}"
            partial = ""
        } else partial = text.trim()
        val combined = text()
        if (!commandOnly && !wakeConfirmed) {
            val match = matcher(combined, settings.sensitivity)
            if (!match.matched || !anchored(combined)) {
                stablePrefix = ""; stableSince = now
                if (final) { finalText = ""; partial = ""; firstSpeech = null; voicedMs = 0 }
                return null
            }
            val prefix = WakeWordMatcher.normalize(match.matchedPhrase.orEmpty())
            if (prefix != stablePrefix) { stablePrefix = prefix; stableSince = now }
            val canonical = Regex("^(?:oye|hey) (?:adis|a dis)$").matches(prefix)
            if (settings.sensitivity == WakeWordMatcher.Sensitivity.STRICT && !Regex("^oye (?:adis|a dis)$").matches(prefix)) return null
            val observedConfidence = this.confidence
            val lexicalSafe = if (canonical) observedConfidence == null || observedConfidence >= settings.minimumConfidence
                else final && observedConfidence != null && observedConfidence >= maxOf(0.90f, settings.minimumConfidence)
            val stable = final || now - stableSince >= settings.stabilityMs
            if (lexicalSafe && stable && voicedMs >= 120) {
                wakeConfirmed = true
                firstSpeech = now
                return Event.WakeConfirmed
            }
        }
        return null
    }
    private fun anchored(text: String): Boolean {
        val first = WakeWordMatcher.normalize(text).substringBefore(' ')
        return first in setOf("oye", "oie", "oy", "oi", "hey", "ey", "eh", "ohe", "oyeh", "hoy", "hola", "ok") || first.startsWith("oyead") || first.startsWith("oiead")
    }
    fun text(): String = listOf(finalText, partial).filter { it.isNotBlank() }.joinToString(" ").trim()
    fun shouldFinalize(now: Long): Boolean = !completed && active && firstSpeech != null &&
        ((lastVoice?.let { now - it >= settings.endSilenceMs } == true && text().isNotBlank()) || now - firstSpeech!! >= settings.maxSpeechMs)
    fun poll(now: Long): Event? {
        if (completed) return null
        if (active && firstSpeech != null && now - firstSpeech!! >= settings.maxSpeechMs) {
            completed = true; return Event.TooLong
        }
        if (commandOnly && (firstSpeech == null || voicedMs < 120) && startedAt != null && now - startedAt!! >= settings.initialSilenceMs) {
            completed = true; return Event.InitialSilence
        }
        return null
    }
    fun finish(): Event? {
        if (completed || !active) return null
        completed = true
        val content = text()
        if (commandOnly) return if (content.isBlank()) Event.InitialSilence else Event.Completed(content, false)
        val match = matcher(content, settings.sensitivity)
        if (!match.matched) return Event.UncertainWake
        val canonical = Regex("^(?:oye|hey) (?:adis|a dis)$").matches(WakeWordMatcher.normalize(match.matchedPhrase.orEmpty()))
        val required = if (canonical) settings.minimumConfidence else maxOf(0.90f, settings.minimumConfidence)
        if (!canonical && wakeConfidence == null) return Event.UncertainWake
        if (settings.sensitivity == WakeWordMatcher.Sensitivity.STRICT && !Regex("^oye (?:adis|a dis)$").matches(WakeWordMatcher.normalize(match.matchedPhrase.orEmpty()))) return Event.UncertainWake
        if (wakeConfidence != null && wakeConfidence!! < required) return Event.UncertainWake
        return Event.Completed(match.remainingCommand, match.isJustActivation)
    }
    fun reset() {
        pendingSettings?.let { settings = it.bounded() }; pendingSettings = null
        startedAt = null; firstSpeech = null; lastVoice = null; voicedMs = 0; previousFrame = null
        completed = false; wakeConfirmed = false; stablePrefix = ""; stableSince = 0
        finalText = ""; partial = ""; confidence = null; wakeConfidence = null
    }
}
