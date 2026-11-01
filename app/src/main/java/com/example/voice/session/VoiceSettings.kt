package com.example.voice.session

import android.content.Context
import com.example.util.WakeWordMatcher

data class VoiceSettings(
    val sensitivity: WakeWordMatcher.Sensitivity = WakeWordMatcher.Sensitivity.NORMAL,
    val noiseRms: Float = 0.002f,
    val initialSilenceMs: Long = 8000,
    val endSilenceMs: Long = 1200,
    val maxSpeechMs: Long = 30000
) {
    fun bounded() = copy(noiseRms = if (noiseRms.isFinite()) noiseRms.coerceIn(0.0002f, 0.10f) else 0.002f,
        initialSilenceMs = initialSilenceMs.coerceIn(4000, 15000), endSilenceMs = endSilenceMs.coerceIn(700, 2200), maxSpeechMs = maxSpeechMs.coerceIn(15000, 60000))
    val voiceThreshold: Float get() = maxOf(0.002f, noiseRms * when (sensitivity) {
        WakeWordMatcher.Sensitivity.STRICT -> 3.2f
        WakeWordMatcher.Sensitivity.NORMAL -> 2.6f
        WakeWordMatcher.Sensitivity.BROAD -> 2.1f
    })
    val stabilityMs: Long get() = when (sensitivity) {
        WakeWordMatcher.Sensitivity.STRICT -> 500
        WakeWordMatcher.Sensitivity.NORMAL -> 350
        WakeWordMatcher.Sensitivity.BROAD -> 250
    }
    val minimumConfidence: Float get() = when (sensitivity) {
        WakeWordMatcher.Sensitivity.STRICT -> 0.88f
        WakeWordMatcher.Sensitivity.NORMAL -> 0.78f
        WakeWordMatcher.Sensitivity.BROAD -> 0.70f
    }
}

class VoiceSettingsStore(context: Context) {
    val preferences = context.applicationContext.getSharedPreferences("adis_voice_prefs", Context.MODE_PRIVATE)
    fun read(): VoiceSettings = VoiceSettings(
        runCatching { WakeWordMatcher.Sensitivity.valueOf(preferences.getString("sensitivity", "NORMAL") ?: "NORMAL") }.getOrDefault(WakeWordMatcher.Sensitivity.NORMAL),
        preferences.getFloat("noise_rms", 0.002f), preferences.getLong("initial_silence_ms", 8000),
        preferences.getLong("end_silence_ms", 1200), preferences.getLong("max_speech_ms", 30000)
    ).bounded()
    fun save(settings: VoiceSettings) {
        val s = settings.bounded()
        preferences.edit().putString("sensitivity", s.sensitivity.name).putFloat("noise_rms", s.noiseRms)
            .putLong("initial_silence_ms", s.initialSilenceMs).putLong("end_silence_ms", s.endSilenceMs)
            .putLong("max_speech_ms", s.maxSpeechMs).apply()
    }
    fun reset() = save(VoiceSettings())
}
