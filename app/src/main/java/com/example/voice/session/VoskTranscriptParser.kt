package com.example.voice.session

import com.example.util.WakeWordMatcher
import org.json.JSONObject

/** Alternative-level acoustic scores are NOT probabilities. Only documented per-word conf is used. */
object VoskTranscriptParser {
    fun parse(json: String): Pair<String, Float?> = try {
        val root = JSONObject(json)
        val best = root.optJSONArray("alternatives")?.optJSONObject(0) ?: root
        val text = best.optString("text", root.optString("partial", "")).trim()
        val words = best.optJSONArray("result")
        val prefix = WakeWordMatcher.match(text).matchedPhrase
        val count = prefix?.let { Regex("[\\p{L}\\p{N}]+").findAll(it).count() } ?: 2
        val scores = (0 until minOf(count, words?.length() ?: 0)).mapNotNull { i ->
            words?.optJSONObject(i)?.optDouble("conf", Double.NaN)?.takeIf { it.isFinite() && it in 0.0..1.0 }
        }
        text to if (scores.size == count) scores.average().toFloat() else null
    } catch (_: Exception) { "" to null }
}
