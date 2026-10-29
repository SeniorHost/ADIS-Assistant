package com.example.engine

import com.example.data.model.ActionType
import com.example.util.WakeWordMatcher

data class ParsedCallIntent(
    val actionType: ActionType,
    val contactName: String?
)

object CallIntentParser {

    private val VIDEO_KEYWORDS = setOf("videollamada", "videollama", "video", "call")
    private val WHATSAPP_KEYWORDS = setOf("whatsapp", "wasap", "wassap", "guasap", "guatsap", "watsap", "wa")
    private val CALL_VERBS = setOf("llama", "llamar", "llámale", "llamale", "llamen", "videollama", "videollamar", "marca", "márcale", "marcale", "marcar", "telefonea", "telefonear", "comunícame", "comunicame")
    private val CALL_NOUNS = setOf("llamada", "videollamada")
    private val FILLER_WORDS = setOf("por", "favor", "puedes", "podrías", "podrias", "quiero", "necesito", "quisiera", "me", "oye", "a", "al", "a la", "con", "para", "le", "por", "de", "un", "una", "llamada", "videollamada", "video", "haz", "hazle", "haceme", "hazme")

    fun parse(commandText: String): ParsedCallIntent? {
        val originalWords = commandText.split(Regex("\\s+")).filter { it.isNotBlank() }
        val normWords = originalWords.map { WakeWordMatcher.normalize(it) }

        // Discard conversational or excluded cases
        val normText = WakeWordMatcher.normalize(commandText)
        if (normText.contains("llamas") || normText.contains("llamo") || normText.contains("llamó") ||
            normText.contains("llámame") || normText.contains("llamame") ||
            normText.contains("te llama") || normText.contains("se llama")) {
            return null
        }

        // 1. Identify Call command: must contain a real call verb or "haz/hazle una llamada/videollamada"
        val hasCallVerb = normWords.any { it in CALL_VERBS }
        val hasCompoundCall = (normWords.any { it in setOf("haz", "hazle", "haceme", "hazme") } &&
                normWords.any { it in CALL_NOUNS })

        if (!hasCallVerb && !hasCompoundCall) return null

        // 2. Identify Action Type
        val actionType = when {
            normWords.any { it in setOf("videollamada", "videollama", "videollamar", "video") } -> ActionType.VIDEOLLAMAR
            normWords.any { it in WHATSAPP_KEYWORDS } -> ActionType.LLAMADA_WHATSAPP
            else -> ActionType.LLAMADA_NORMAL
        }

        // 3. Extract Contact Name (using original words for preservation of tildes/casing)
        val toRemove = CALL_VERBS + CALL_NOUNS + WHATSAPP_KEYWORDS + VIDEO_KEYWORDS + FILLER_WORDS
        val contactWords = originalWords.filterIndexed { index, _ ->
            WakeWordMatcher.normalize(originalWords[index]) !in toRemove
        }

        val contactName = if (contactWords.isNotEmpty()) {
            contactWords.joinToString(" ").trim()
        } else {
            null
        }

        return ParsedCallIntent(actionType, contactName)
    }
}
