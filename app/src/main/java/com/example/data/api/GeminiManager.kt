package com.example.data.api

import com.example.BuildConfig
import com.example.data.model.ActionType
import com.example.data.model.AdisIntentResult
import com.example.data.model.ChatMessage
import com.example.data.model.IntentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

class GeminiManager(
    private val getCustomApiKey: suspend () -> String? = { null },
    private val isConnected: () -> Boolean = { true },
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS).build(),
    private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta/models",
    private val models: List<String> = listOf("gemini-3.5-flash-lite", "gemini-3.8-flash"),
    private val cooldown: ApiCooldown = ApiCooldown()
) {
    suspend fun processUserQuery(query: String, conversationHistory: List<ChatMessage> = emptyList()): Result<AdisIntentResult> = withContext(Dispatchers.IO) {
        val waitSeconds = cooldown.remainingSeconds()
        if (waitSeconds > 0) return@withContext Result.failure(IllegalStateException("Cuota agotada (HTTP 429). Espera $waitSeconds segundos antes de otra consulta externa. Los comandos locales siguen disponibles."))
        if (query.isBlank()) return@withContext Result.failure(IllegalArgumentException("La consulta está vacía."))
        val key = getCustomApiKey()?.trim().takeUnless { it.isNullOrEmpty() }
            ?: BuildConfig.GEMINI_API_KEY.trim()
        if (key.isBlank() || key == "MY_GEMINI_API_KEY") return@withContext Result.failure(IllegalStateException("Configura una clave de Gemini en Ajustes. Una clave no habilita por sí sola búsquedas recientes."))
        if (!isConnected()) return@withContext Result.failure(IOException("No hay una conexión a Internet validada. Los comandos locales siguen disponibles."))
        val fresh = OnlineQueryPolicy.needsFreshSources(query)
        try {
            for ((index, model) in models.withIndex()) {
                val contents = JSONArray()
                // Only the explicit external question leaves the device; local history is never sent.
                contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", query))))
                val body = JSONObject().put("contents", contents)
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text",
                        "Eres ADIS. Responde en español con precisión. Solo respondes preguntas: nunca ejecutas ni propones JSON de acciones del teléfono. No afirmes tener acceso a Internet o a datos recientes sin usar la herramienta de búsqueda. Si la consulta depende de actualidad, consulta fuentes y declara toda limitación; no inventes fechas o resultados."))))
                    .put("generationConfig", JSONObject().put("temperature", 0.2).put("maxOutputTokens", 1200))
                if (fresh) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                val request = Request.Builder().url("$baseUrl/$model:generateContent")
                    .header("x-goog-api-key", key).post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        if (response.code == 429) {
                            val wait = cooldown.record429(response.header("Retry-After"))
                            return@withContext Result.failure(IllegalStateException("Cuota agotada (HTTP 429). Reintenta una consulta externa en $wait segundos. Los comandos locales siguen disponibles."))
                        }
                        if ((response.code == 404 || (fresh && response.code == 400)) && index < models.lastIndex) return@use
                        return@withContext Result.failure(IllegalStateException(OnlineQueryPolicy.httpError(response.code)))
                    }
                    val json = JSONObject(response.body?.string().orEmpty())
                    val candidate = json.optJSONArray("candidates")?.optJSONObject(0)
                        ?: return@withContext Result.failure(IllegalStateException("El proveedor no devolvió una respuesta; puede haber aplicado un filtro de seguridad."))
                    val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
                    val text = (0 until (parts?.length() ?: 0)).mapNotNull { parts?.optJSONObject(it)?.takeUnless { p -> p.optBoolean("thought") }?.optString("text") }
                        .filter { it.isNotBlank() }.joinToString("\n").trim()
                    if (text.isBlank()) return@withContext Result.failure(IllegalStateException("El proveedor devolvió una respuesta vacía o bloqueada."))
                    val grounding = candidate.optJSONObject("groundingMetadata")
                    val chunks = grounding?.optJSONArray("groundingChunks")
                    val supports = grounding?.optJSONArray("groundingSupports")
                    val used = mutableSetOf<Int>()
                    for (i in 0 until (supports?.length() ?: 0)) {
                        val support = supports?.optJSONObject(i) ?: continue
                        val segment = support.optJSONObject("segment")?.optString("text")
                        if (segment.isNullOrBlank() || !text.contains(segment)) continue
                        val indices = support.optJSONArray("groundingChunkIndices") ?: continue
                        for (j in 0 until indices.length()) used.add(indices.optInt(j, -1))
                    }
                    val sources = used.sorted().mapNotNull { i ->
                        val web = chunks?.optJSONObject(i)?.optJSONObject("web") ?: return@mapNotNull null
                        val uri = web.optString("uri")
                        if (!uri.startsWith("https://") || uri.any { it.isWhitespace() }) return@mapNotNull null
                        "${web.optString("title", "Fuente")}: $uri"
                    }.distinct()
                    val answer = if (fresh && sources.isEmpty()) {
                        if (com.example.util.WakeWordMatcher.normalize(query).contains("sismo") || com.example.util.WakeWordMatcher.normalize(query).contains("terremoto")) OnlineQueryPolicy.UNVERIFIED
                        else "No pude verificar información reciente con fuentes actualizadas. No puedo confirmar fechas ni resultados de esta consulta."
                    } else text + if (sources.isNotEmpty()) "\n\nFuentes:\n" + sources.joinToString("\n") else ""
                    return@withContext Result.success(AdisIntentResult(IntentType.PREGUNTA, ActionType.NINGUNA, respuesta = answer))
                }
            }
            Result.failure(IllegalStateException("No hay un modelo disponible para esta consulta."))
        } catch (e: CancellationException) { throw e
        } catch (e: SocketTimeoutException) {
            Result.failure(IOException("El proveedor tardó demasiado en responder. Inténtalo más tarde."))
        } catch (e: IOException) {
            Result.failure(IOException("No se pudo conectar con el proveedor. Revisa la conexión, DNS o VPN."))
        } catch (e: Exception) {
            // Never expose provider bodies, request URLs, user history or keys in logs/errors.
            Result.failure(IllegalStateException("La respuesta del proveedor no tenía un formato válido."))
        }
    }

    fun classifyLocally(text: String): AdisIntentResult {
        val lower = text.lowercase().trim()

        val wakeWords = listOf("oye adis", "hola adis", "adis", "oye alice", "oye addis", "oie adis", "oye a dis")
        if (wakeWords.any { lower == it || lower == "$it?" || lower == "¡$it!" }) {
            return AdisIntentResult(
                tipo = IntentType.SOLO_ACTIVACION,
                accion = ActionType.NINGUNA,
                respuesta = "Dime"
            )
        }

        var cleaned = text.trim()
        for (w in wakeWords) {
            if (cleaned.lowercase().startsWith(w)) {
                cleaned = cleaned.substring(w.length).trim().removePrefix(",").trim()
            }
        }

        // Probar MessageIntentParser
        val msgIntent = com.example.engine.MessageIntentParser.parse(cleaned)
        if (msgIntent != null) {
            val contact = msgIntent.contactName
            val resp = when (msgIntent.actionType) {
                ActionType.ABRIR_CHAT -> if (contact != null) "Abriendo chat de $contact" else "Abriendo chat"
                ActionType.REPRODUCIR_AUDIO -> if (contact != null) "Reproduciendo audio de $contact" else "Reproduciendo audio"
                ActionType.TRANSCRIBIR_AUDIO -> if (contact != null) "Transcribiendo audio de $contact" else "Transcribiendo audio"
                ActionType.LEER_MENSAJES -> if (contact != null) "Leyendo mensajes de $contact" else "Revisando pendientes"
                ActionType.RESPONDER_MENSAJE -> "Respondiendo"
                else -> "Listo"
            }
            return AdisIntentResult(
                tipo = IntentType.COMANDO,
                accion = msgIntent.actionType,
                contacto = contact,
                mensaje = msgIntent.text,
                respuesta = resp
            )
        }

        val callIntent = com.example.engine.CallIntentParser.parse(cleaned)
        if (callIntent != null) {
            val contact = callIntent.contactName
            val action = callIntent.actionType
            val resp = when (action) {
                ActionType.LLAMADA_NORMAL -> if (contact != null) "Llamando a $contact" else "¿A quién llamo?"
                ActionType.LLAMADA_WHATSAPP -> if (contact != null) "Llamando a $contact por WhatsApp" else "¿A quién llamo por WhatsApp?"
                ActionType.VIDEOLLAMAR -> if (contact != null) "Videollamando a $contact" else "¿A quién videollamo?"
                else -> "Llamando"
            }
            return AdisIntentResult(
                tipo = IntentType.COMANDO,
                accion = action,
                contacto = contact,
                respuesta = resp
            )
        }

        if (cleaned.startsWith("responde") || cleaned.startsWith("responder") || cleaned.contains("contesta")) {
            val contact = extractContact(cleaned, listOf("a", "le a"))
            val msg = extractMessageAfter(cleaned, listOf("que", "dile que", "diciendo"))
            return AdisIntentResult(
                tipo = IntentType.COMANDO,
                accion = ActionType.RESPONDER_MENSAJE,
                contacto = contact,
                mensaje = msg,
                respuesta = if (msg != null) "Respondiendo" else "¿Qué respondo?"
            )
        }

        if (cleaned.contains("manda un mensaje") || cleaned.contains("envía un mensaje") ||
            cleaned.contains("escribe a") || cleaned.contains("escríbele a") ||
            cleaned.contains("mensaje a") || cleaned.contains("enviar mensaje") ||
            cleaned.contains("mándale a") || cleaned.contains("whatsapp a")) {

            val contact = extractContact(cleaned, listOf("a", "para", "escríbele a", "mándale a"))
            val msg = extractMessageAfter(cleaned, listOf("dile que", "y dile que", "diciendo", "que", "con el texto", "diciéndole"))

            return AdisIntentResult(
                tipo = IntentType.COMANDO,
                accion = ActionType.ENVIAR_MENSAJE,
                contacto = contact,
                mensaje = msg,
                respuesta = if (contact != null) "Enviando a $contact" else "¿A quién escribo?"
            )
        }

        val localAnswer = when {
            cleaned.contains("quién eres") || cleaned.contains("quien eres") -> "Soy Adis."
            cleaned.contains("cómo estás") || cleaned.contains("como estas") -> "Todo bien."
            cleaned.contains("qué puedes hacer") || cleaned.contains("que sabes hacer") || cleaned.contains("ayuda") ->
                "Manejo llamadas, mensajes y audios."
            cleaned.contains("hora") -> {
                val now = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                "Son las $now"
            }
            cleaned.contains("fecha") || cleaned.contains("qué día es") -> {
                val date = java.text.SimpleDateFormat("EEEE d 'de' MMMM", java.util.Locale.forLanguageTag("es-CL")).format(java.util.Date())
                "Hoy es $date"
            }
            cleaned.contains("gracias") -> "De nada"
            else -> "No pude conectar. Repite."
        }

        return AdisIntentResult(
            tipo = IntentType.PREGUNTA,
            accion = ActionType.NINGUNA,
            respuesta = localAnswer
        )
    }

    private fun extractContact(text: String, keywords: List<String>): String? {
        val parts = text.split(" ")
        for (kw in keywords) {
            val kwParts = kw.split(" ")
            val idx = parts.indexOf(kwParts.last())
            if (idx != -1 && idx + 1 < parts.size) {
                val potential = parts[idx + 1]
                    .replace(",", "")
                    .replace(".", "")
                    .replace("?", "")
                    .replace("!", "")
                    .trim()
                if (potential.isNotEmpty() && !listOf("que", "un", "el", "la", "mi", "mis").contains(potential.lowercase())) {
                    return potential.replaceFirstChar { it.uppercase() }
                }
            }
        }
        return null
    }

    private fun extractMessageAfter(text: String, triggers: List<String>): String? {
        for (trigger in triggers) {
            val idx = text.indexOf(trigger)
            if (idx != -1) {
                val sub = text.substring(idx + trigger.length).trim()
                if (sub.isNotBlank()) {
                    return sub.replaceFirstChar { it.uppercase() }
                }
            }
        }
        return null
    }
}

