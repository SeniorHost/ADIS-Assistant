package com.example.util

import java.text.Normalizer

data class WakeWordMatchResult(
    val matched: Boolean,
    val matchedPhrase: String? = null,
    val remainingCommand: String? = null,
    val isJustActivation: Boolean = true
)

object WakeWordMatcher {

    enum class Sensitivity { STRICT, NORMAL, BROAD }

    private val FIRST_WORDS = setOf("oye", "oie", "oy", "hey", "ey", "oi", "eh", "ohe", "oyeh", "hoy", "hola", "ok")
    private val SECOND_WORD_REGEX_NORMAL = Regex("^a(r?[dg]|t)i[sfzhxctdnkjv]{0,2}$")
    private val ADIOS_REGEX = Regex("^adios?$")
    private val ADYS_REGEX = Regex("^adys?$")
    private val ADY_REGEX = Regex("^ady$")
    private val GLUED_REGEX = Regex("^(oye|oie|oy|oi|hey|ey|eh|ohe|oyeh|hoy|hola|ok)a(r?[dg]|t)i[sfzhxctdnkjv]{0,2}$")
    private val GLUED_ADIOS_REGEX = Regex("^(oye|oie|hey)adios$")
    private val THIRD_WORD_REGEX = Regex("^[dg]i[sfzhxctn]?$")

    fun normalize(text: String): String {
        if (text.isBlank()) return ""
        val lower = text.lowercase().trim()
        val nfd = Normalizer.normalize(lower, Normalizer.Form.NFD)
        val withoutAccents = nfd.replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        val cleaned = withoutAccents.replace("[^a-z0-9 ]".toRegex(), " ")
        return cleaned.replace("\\s+".toRegex(), " ").trim()
    }

    private fun getSecondWordRegex(sensitivity: Sensitivity): Regex = when (sensitivity) {
        Sensitivity.STRICT -> Regex("^adi[sg]$")
        Sensitivity.NORMAL -> SECOND_WORD_REGEX_NORMAL
        Sensitivity.BROAD -> Regex("^a[dg]i[sfzhxctdnkjv]{0,3}$")
    }

    private fun isSecondWordMatch(word: String, sensitivity: Sensitivity): Boolean {
        val w = word.lowercase()
        return if (sensitivity == Sensitivity.STRICT) w == "adis" else getSecondWordRegex(Sensitivity.NORMAL).matches(w) || (sensitivity == Sensitivity.BROAD && getSecondWordRegex(Sensitivity.BROAD).matches(w)) || ADIOS_REGEX.matches(w) || ADYS_REGEX.matches(w) || ADY_REGEX.matches(w)
    }

    fun match(rawText: String, sensitivity: Sensitivity = Sensitivity.NORMAL): WakeWordMatchResult {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return WakeWordMatchResult(matched = false)

        val tokens = Regex("[\\p{L}\\p{N}]+").findAll(trimmed).toList()
        if (tokens.isEmpty()) return WakeWordMatchResult(false)
        val normalized = tokens.map { normalize(it.value) }
        fun result(end: Int): WakeWordMatchResult {
            val remainder = trimmed.substring(tokens[end].range.last + 1).trimStart(' ', ',', ':', ';', '!', '.', '—', '-')
            return WakeWordMatchResult(true, trimmed.substring(tokens.first().range.first, tokens[end].range.last + 1), remainder.ifBlank { null }, remainder.isBlank())
        }
        // Consume only the matched prefix, never compact the complete command into the wake phrase.
        val glued = normalized.first()
        for (starter in FIRST_WORDS.sortedByDescending { it.length }) {
            if (glued.startsWith(starter) && isSecondWordMatch(glued.removePrefix(starter), sensitivity)) return result(0)
        }
        if (normalized[0] !in FIRST_WORDS) return WakeWordMatchResult(false)
        if (tokens.size >= 3 && normalized[1] == "a" && isSecondWordMatch("a" + normalized[2], sensitivity)) return result(2)
        if (tokens.size >= 2 && isSecondWordMatch(normalized[1], sensitivity)) return result(1)
        return WakeWordMatchResult(false)
    }
}
