package com.example.util

import android.content.Context

/** Local, opt-in transcription calibration. No audio or transcripts leave the device. */
object WakeCalibration {
    private const val PREF = "adis_wake_calibration"
    private const val POS = "positive"
    private const val NEG = "negative"
    private const val MAX_VARIANTS = 40
    private val starters = setOf("oye", "oie", "oy", "oi", "hey", "ey")

    private fun counts(context: Context, key: String): MutableMap<String, Int> {
        val encoded = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(key, "") ?: ""
        return encoded.split("\n").mapNotNull { line ->
            val separator = line.lastIndexOf('|')
            if (separator < 1) null else {
                val count = line.substring(separator + 1).toIntOrNull() ?: 0
                if (count > 0) line.substring(0, separator) to count else null
            }
        }.toMap().toMutableMap()
    }

    private fun store(context: Context, key: String, values: Map<String, Int>) {
        val encoded = values.entries.sortedByDescending { it.value }.take(MAX_VARIANTS)
            .joinToString("\n") { "${it.key}|${it.value}" }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(key, encoded).apply()
    }

    fun sampleCount(context: Context): Int = counts(context, POS).values.sum()
    fun variants(context: Context): List<Pair<String, Int>> = counts(context, POS).toList().sortedByDescending { it.second }

    /** Only short wake phrases with an explicit opening word are eligible. */
    private fun candidate(text: String): String? {
        val words = WakeWordMatcher.normalize(text).split(' ').filter { it.isNotBlank() }
        if (words.size !in 2..3 || words.first() !in starters) return null
        if (words.any { it.length > 14 }) return null
        return words.joinToString(" ")
    }

    fun record(context: Context, transcript: String, intendedWake: Boolean): Boolean {
        val key = candidate(transcript) ?: return false
        val target = if (intendedWake) POS else NEG
        val map = counts(context, target)
        map[key] = (map[key] ?: 0) + 1
        store(context, target, map)
        return true
    }

    fun match(context: Context, transcript: String): WakeWordMatchResult? {
        val words = WakeWordMatcher.normalize(transcript).split(' ').filter { it.isNotBlank() }
        if (words.size < 2) return null
        val positive = counts(context, POS)
        val negative = counts(context, NEG)
        // Match a prefix only. Two confirmed examples and zero negative examples required.
        for (length in 3 downTo 2) {
            if (words.size < length) continue
            val prefix = words.take(length).joinToString(" ")
            if ((positive[prefix] ?: 0) >= 2 && (negative[prefix] ?: 0) == 0) {
                val spans = Regex("[\\p{L}\\p{N}]+").findAll(transcript).toList()
                val remaining = transcript.substring(spans[length - 1].range.last + 1).trimStart(' ', ',', ':', ';', '!', '.', '—', '-').ifBlank { null }
                return WakeWordMatchResult(true, prefix, remaining, remaining == null)
            }
        }
        return null
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
