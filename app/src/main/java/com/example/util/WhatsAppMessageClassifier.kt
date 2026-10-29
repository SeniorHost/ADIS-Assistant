package com.example.util

object WhatsAppMessageClassifier {
    data class AnalysisResult(
        val mappedText: String,
        val isVoiceNote: Boolean,
        val durationSec: Int
    )

    fun analyzeContent(raw: String): AnalysisResult {
        val trimmed = raw.trim()
        val lower = trimmed.lowercase()

        val durationRegex = Regex("(\\d+):(\\d{2})")
        val durationMatch = durationRegex.find(trimmed)
        var durationSec = 0
        if (durationMatch != null) {
            val min = durationMatch.groupValues[1].toIntOrNull() ?: 0
            val sec = durationMatch.groupValues[2].toIntOrNull() ?: 0
            durationSec = min * 60 + sec
        }

        val hasVoiceKeyword = lower.contains("🎤") ||
                lower.contains("mensaje de voz") ||
                lower.contains("nota de voz") ||
                lower.contains("voice message") ||
                lower.contains("audio") ||
                lower.contains("voz")

        val isVoiceNote = hasVoiceKeyword || (durationMatch != null && trimmed == durationMatch.value)

        val mappedText = when {
            isVoiceNote -> if (durationSec > 0) "audio de ${durationSec}s" else "un audio"
            lower.contains("📷") || lower.contains("foto") || lower.contains("photo") -> "te mandó una foto"
            lower.contains("📹") || lower.contains("video") -> "te mandó un video"
            lower.contains("sticker") || lower.contains("pegatina") -> "te mandó un sticker"
            lower.contains("documento") || lower.contains("document") || lower.contains("archivo") -> "te mandó un documento"
            lower.contains("ubicación") || lower.contains("ubicacion") || lower.contains("location") -> "te mandó su ubicación"
            else -> trimmed
        }

        return AnalysisResult(mappedText, isVoiceNote, if (isVoiceNote) durationSec else 0)
    }
}
