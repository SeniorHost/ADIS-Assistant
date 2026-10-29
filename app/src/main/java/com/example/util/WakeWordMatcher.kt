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
        return getSecondWordRegex(sensitivity).matches(w) || ADIOS_REGEX.matches(w) || ADYS_REGEX.matches(w) || ADY_REGEX.matches(w)
    }

    fun match(rawText: String, sensitivity: Sensitivity = Sensitivity.NORMAL): WakeWordMatchResult {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return WakeWordMatchResult(matched = false)

        val norm = normalize(trimmed)
        val compact = norm.replace(" ", "")

        // 4. Frase pegada
        if (GLUED_REGEX.matches(compact) || GLUED_ADIOS_REGEX.matches(compact)) {
            return WakeWordMatchResult(matched = true, matchedPhrase = trimmed, isJustActivation = true)
        }

        val rawWords = trimmed.split("\\s+".toRegex()).filter { it.isNotBlank() }
        val normalizedWords = rawWords.map { normalize(it) }

        if (rawWords.isEmpty()) return WakeWordMatchResult(matched = false)

        val searchLimit = kotlin.math.min(2, rawWords.size)
        for (i in 0 until searchLimit) {
            val first = normalizedWords[i]
            if (first in FIRST_WORDS) {
                // Caso A: Primera palabra + "a" + "dis"/"dios" etc
                if (i + 2 < rawWords.size && normalizedWords[i + 1] == "a") {
                    val third = normalizedWords[i + 2]
                    if (isSecondWordMatch(third, sensitivity) || third == "dios") {
                        val matchedPhrase = "${rawWords[i]} ${rawWords[i + 1]} ${rawWords[i + 2]}"
                        val remainingWords = rawWords.drop(i + 3).joinToString(" ").trim()
                        val cleanedCommand = cleanCommand(remainingWords)
                        return WakeWordMatchResult(matched = true, matchedPhrase = matchedPhrase, remainingCommand = cleanedCommand, isJustActivation = cleanedCommand.isNullOrBlank())
                    }
                }

                // Caso B: Primera palabra + segunda palabra (regex)
                if (i + 1 < rawWords.size) {
                    val second = normalizedWords[i + 1]
                    if (isSecondWordMatch(second, sensitivity)) {
                        val matchedPhrase = "${rawWords[i]} ${rawWords[i + 1]}"
                        val remainingWords = rawWords.drop(i + 2).joinToString(" ").trim()
                        val cleanedCommand = cleanCommand(remainingWords)
                        return WakeWordMatchResult(matched = true, matchedPhrase = matchedPhrase, remainingCommand = cleanedCommand, isJustActivation = cleanedCommand.isNullOrBlank())
                    }
                }
            }
        }

        return WakeWordMatchResult(matched = false)
    }

    private fun cleanCommand(text: String): String? {
        var clean = text.trim()
        var changed = true
        while (changed) {
            changed = false
            if (clean.startsWith("por favor ", ignoreCase = true)) {
                clean = clean.substring(10).trim()
                changed = true
            } else if (clean.startsWith("y ", ignoreCase = true)) {
                clean = clean.substring(2).trim()
                changed = true
            } else if (clean.startsWith("que ", ignoreCase = true)) {
                clean = clean.substring(4).trim()
                changed = true
            }
        }
        return if (clean.isBlank()) null else clean
    }
}
