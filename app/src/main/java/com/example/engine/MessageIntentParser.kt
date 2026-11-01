package com.example.engine

import com.example.data.model.ActionType
import com.example.util.WakeWordMatcher

data class ParsedMessageIntent(
    val actionType: ActionType,
    val contactName: String? = null,
    val text: String? = null
)

object MessageIntentParser {

    private val STOP_WORDS = setOf(
        "de", "del", "la", "el", "los", "las", "un", "una", "al", "a",
        "por", "que", "en", "para", "mi", "mis", "con", "me", "le", "se",
        "chat", "whatsapp", "wasap", "mensaje", "mensajes", "audio", "audios", "nota", "voz",
        "reproduce", "reproducir", "pon", "ponme", "escucha", "escuchemos", "play", "dale",
        "dice", "dijo", "mando", "escribio", "puso", "quiere", "conto", "dejo",
        "abre", "abreme", "muestra", "muestrame", "ve", "vete", "abrir",
        "lee", "leeme", "leer", "transcribe", "transcribeme", "resume", "resumeme",
        "revisa", "revisame", "cuenta", "cuentame", "dime"
    )

    fun parse(rawQuery: String): ParsedMessageIntent? {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return null

        val norm = WakeWordMatcher.normalize(trimmed)
        if (norm in setOf("abre whatsapp", "abre el whatsapp", "abrir whatsapp", "inicia whatsapp", "iniciar whatsapp")) return null

        // Comando de envío explícito: funciona sin Gemini.
        // Mantener el contenido original del mensaje, incluidos acentos y puntuación.
        val sendPattern = Regex(
            """(?i)^(?:(?:oye|hola)\s+adis[,!]?\s*)?(?:mandale|mándale|enviale|envíale|manda|envia|envía|escribele|escríbele)\s+(?:(?:un|el)\s+mensaje\s+)?(?:(?:por\s+)?(?:whatsapp|wasap)\s+)?(?:a\s+)?(.+?)\s+(?:y\s+)?(?:dile(?:\s+que)?|diciendo|con\s+el\s+texto|que\s+diga)\s+(.+)$"""
        )
        val sendMatch = sendPattern.matchEntire(trimmed)
        if (sendMatch != null) {
            val contact = sendMatch.groupValues[1].trim().trim(',', ':')
            val message = sendMatch.groupValues[2].trim()
            if (contact.isNotBlank() && message.isNotBlank()) {
                return ParsedMessageIntent(ActionType.ENVIAR_MENSAJE, contact, message)
            }
        }

        // 1. D) DECIR QUÉ DICE UN AUDIO (transcribir y leer en voz alta)
        // Ej: "qué dice el audio que mandó {contacto}", "transcribe el audio de {contacto}", "de qué trata el audio de {contacto}", "resúmeme el audio"
        val transcribeTriggers = com.example.commands.CommandRegistry.transcribeTriggers
        for (tr in transcribeTriggers) {
            if (norm == tr || norm.startsWith("$tr ")) {
                val contact = extractContact(trimmed, listOf(tr, "de", "que mando", "que envio"))
                return ParsedMessageIntent(ActionType.TRANSCRIBIR_AUDIO, contact)
            }
        }

        // 2. C) REPRODUCIR AUDIO (en el propio WhatsApp)
        // Ej: "reproduce el audio de {contacto}", "pon el audio de {contacto}", "play al audio", "dale play al audio", "escucha el audio", "tengo audios", "pon los audios sin escuchar"
        val playTriggers = com.example.commands.CommandRegistry.playTriggers
        for (tr in playTriggers) {
            if (norm == tr || norm.startsWith("$tr ")) {
                val contact = extractContact(trimmed, listOf(tr, "de", "que mando", "que envio"))
                return ParsedMessageIntent(ActionType.REPRODUCIR_AUDIO, contact)
            }
        }

        // 3. B) ABRIR CHAT
        // Ej: "abre el chat de {contacto}", "abre el whatsapp de {contacto}", "muéstrame el chat de {contacto}", "ve al chat de {contacto}"
        val openChatTriggers = com.example.commands.CommandRegistry.openChatTriggers
        for (tr in openChatTriggers) {
            if (norm == tr || norm.startsWith("$tr ")) {
                val contact = extractContact(trimmed, listOf(tr, "de", "con", "que mando"))
                return ParsedMessageIntent(ActionType.ABRIR_CHAT, contact)
            }
        }

        // 4. A) LEER MENSAJES (texto)
        // Ej: "léeme el mensaje de {contacto}", "qué dice {contacto}", "qué me escribió {contacto}", "tengo mensajes", "quién me escribió", etc.
        val readSpecificTriggers = com.example.commands.CommandRegistry.readSpecificTriggers
        for (tr in readSpecificTriggers) {
            if (norm == tr || norm.startsWith("$tr ")) {
                val contact = extractContact(trimmed, listOf(tr, "de", "que mando", "que escribio"))
                return ParsedMessageIntent(ActionType.LEER_MENSAJES, contact)
            }
        }

        val generalReadTriggers = com.example.commands.CommandRegistry.generalReadTriggers
        for (tr in generalReadTriggers) {
            if (norm == tr || norm.startsWith("$tr ")) {
                return ParsedMessageIntent(ActionType.LEER_MENSAJES, null)
            }
        }

        // E) RESPONDER MENSAJE
        // Ej: "responde a {contacto} {texto}", "contéstale a {contacto} {texto}"
        if (norm.startsWith("responde ") || norm.startsWith("responder ") || norm.startsWith("contesta ") || norm.startsWith("contestale ")) {
            val replyParsed = parseReply(trimmed)
            if (replyParsed != null) return replyParsed
        }

        return null
    }

    private fun extractContact(originalText: String, triggers: List<String>): String? {
        val originalWords = originalText.split(Regex("\\s+")).filter { it.isNotBlank() }
        val normWords = originalWords.map { WakeWordMatcher.normalize(it) }

        // Localizar palabras que coincidan con los triggers
        val triggerTokens = mutableSetOf<String>()
        for (tr in triggers) {
            WakeWordMatcher.normalize(tr).split(" ").filter { it.isNotBlank() }.forEach { triggerTokens.add(it) }
        }

        val candidateWords = mutableListOf<String>()
        for (i in originalWords.indices) {
            val nw = normWords[i]
            if (nw !in triggerTokens && nw !in STOP_WORDS && nw.length >= 2) {
                candidateWords.add(originalWords[i])
            }
        }

        return if (candidateWords.isNotEmpty()) {
            candidateWords.joinToString(" ").trim()
        } else {
            null
        }
    }

    private fun parseReply(originalText: String): ParsedMessageIntent? {
        val words = originalText.split(Regex("\\s+")).filter { it.isNotBlank() }
        val normWords = words.map { WakeWordMatcher.normalize(it) }

        // Buscar conectores como "que", "diciendo", "con"
        var contactEndIdx = -1
        var textStartIdx = -1

        for (i in 1 until normWords.size) {
            if (normWords[i] in setOf("que", "diciendo", "y dile que", "dile que")) {
                contactEndIdx = i
                textStartIdx = i + 1
                break
            }
        }

        val contact = if (contactEndIdx > 1) {
            val contactTokens = words.subList(1, contactEndIdx).filter {
                val nw = WakeWordMatcher.normalize(it)
                nw !in setOf("a", "le", "al")
            }
            if (contactTokens.isNotEmpty()) contactTokens.joinToString(" ") else null
        } else if (words.size >= 2) {
            val w1 = WakeWordMatcher.normalize(words[1])
            if (w1 !in setOf("a", "le", "al")) words[1] else words.getOrNull(2)
        } else null

        val text = if (textStartIdx != -1 && textStartIdx < words.size) {
            words.subList(textStartIdx, words.size).joinToString(" ").trim()
        } else null

        return ParsedMessageIntent(ActionType.RESPONDER_MENSAJE, contact, text)
    }
}
