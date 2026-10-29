package com.example.data.api

import android.util.Log
import com.example.BuildConfig
import com.example.data.model.ActionType
import com.example.data.model.AdisIntentResult
import com.example.data.model.ChatMessage
import com.example.data.model.IntentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GeminiManager(
    private val getCustomApiKey: suspend () -> String? = { null }
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    companion object {
        private const val TAG = "GeminiManager"
        private const val MODEL_NAME = "gemini-2.5-flash"
        private const val FALLBACK_MODEL_NAME = "gemini-2.5-flash-lite"
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

        private val SYSTEM_INSTRUCTION = """
            Eres Adis, una asistente virtual personal en español, breve y precisa. Para preguntas de actualidad, usa Google Search si está disponible. No inventes información reciente.
            Tus confirmaciones deben ser de máximo 5 palabras ("Listo", "Llamando a Juan", "Enviado").
            
            Debes responder ÚNICAMENTE con un JSON válido con la siguiente estructura exacta:
            {
              "tipo": "comando" | "pregunta" | "solo_activacion",
              "accion": "enviar_mensaje" | "llamar" | "videollamar" | "leer_mensajes" | "responder_mensaje" | "abrir_chat" | "reproducir_audio" | "transcribir_audio" | "ninguna",
              "contacto": "nombre del contacto o null si no aplica",
              "mensaje": "texto del mensaje o null si no aplica",
              "respuesta": "tu respuesta verbal ultra concisa (máximo 5 palabras para confirmaciones de comandos)"
            }
            
            Reglas importantes:
            1. Si el usuario solo dice la activación ("Oye Adis", "Adis", "Hola Adis"):
               - tipo: "solo_activacion"
               - accion: "ninguna"
               - contacto: null
               - mensaje: null
               - respuesta: "Dime"
            2. Si solicita enviar un mensaje:
               - tipo: "comando"
               - accion: "enviar_mensaje"
               - contacto: nombre
               - mensaje: texto
               - respuesta: "Enviando mensaje"
            3. Si solicita llamar:
               - tipo: "comando"
               - accion: "llamar"
               - contacto: nombre
               - respuesta: "Llamando a [contacto]"
            4. Si solicita videollamada:
               - tipo: "comando"
               - accion: "videollamar"
               - contacto: nombre
               - respuesta: "Videollamando a [contacto]"
            5. Si solicita leer mensajes o notificaciones pendientes:
               - tipo: "comando"
               - accion: "leer_mensajes"
               - contacto: nombre o null
               - respuesta: "Revisando pendientes"
            6. Si solicita abrir chat:
               - tipo: "comando"
               - accion: "abrir_chat"
               - contacto: nombre o null
               - respuesta: "Abriendo chat"
            7. Si solicita reproducir un audio / nota de voz:
               - tipo: "comando"
               - accion: "reproducir_audio"
               - contacto: nombre o null
               - respuesta: "Reproduciendo audio"
            8. Si solicita transcribir o saber qué dice un audio:
               - tipo: "comando"
               - accion: "transcribir_audio"
               - contacto: nombre o null
               - respuesta: "Transcribiendo audio"
            9. Si solicita responder a un mensaje:
               - tipo: "comando"
               - accion: "responder_mensaje"
               - contacto: nombre si se indica
               - mensaje: texto de la respuesta
               - respuesta: "Respondiendo"
            10. Si es una pregunta o saludo general:
               - tipo: "pregunta"
               - accion: "ninguna"
               - respuesta: respuesta informativa en español (2 o 3 oraciones cuando haga falta).
        """.trimIndent()
    }

    suspend fun processUserQuery(
        query: String,
        conversationHistory: List<ChatMessage> = emptyList()
    ): Result<AdisIntentResult> = withContext(Dispatchers.IO) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("La consulta no puede estar vacía"))
        }

        val customKey = getCustomApiKey()?.trim()
        val apiKey = if (!customKey.isNullOrEmpty()) {
            customKey
        } else {
            try {
                BuildConfig.GEMINI_API_KEY
            } catch (e: Throwable) {
                ""
            }
        }

        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.w(TAG, "Clave GEMINI_API_KEY no configurada. Usando clasificador local.")
            val localResult = classifyLocally(trimmedQuery)
            val finalResult = if (localResult.tipo == IntentType.PREGUNTA) {
                localResult.copy(respuesta = "Configura tu clave de Gemini en Ajustes para buscar información en internet.")
            } else {
                localResult
            }
            return@withContext Result.success(finalResult)
        }

        var lastError = "No se recibió una respuesta válida de Gemini."
        // Direct request avoids listing all models for every question.
        val modelsToTry = listOf(MODEL_NAME, FALLBACK_MODEL_NAME)
        for (modelName in modelsToTry) {
            val result = callGeminiWithModel(modelName, apiKey, trimmedQuery, conversationHistory)
            if (result != null) {
                return@withContext Result.success(result)
            }
            lastError = lastRequestError
        }

        Result.failure(IllegalStateException(lastError))
    }

    // Consultar los modelos disponibles para esta clave antes de generar contenido.
    // Evita depender de nombres de modelos retirados o no habilitados.
    private fun discoverAvailableModels(apiKey: String): List<String> {
        return try {
            val request = Request.Builder()
                .url(BASE_URL + "?pageSize=100")
                .header("x-goog-api-key", apiKey)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    lastRequestError = "No se pudo consultar modelos de Gemini (HTTP ${response.code})."
                    return emptyList()
                }
                val models = JSONObject(response.body?.string().orEmpty()).optJSONArray("models")
                    ?: return emptyList()
                val supported = mutableListOf<String>()
                for (i in 0 until models.length()) {
                    val model = models.optJSONObject(i) ?: continue
                    val methods = model.optJSONArray("supportedGenerationMethods") ?: continue
                    if ((0 until methods.length()).none { methods.optString(it) == "generateContent" }) continue
                    val name = model.optString("name").removePrefix("models/")
                    if (name.startsWith("gemini-") && !name.contains("embedding") && !name.contains("image") && !name.contains("tts")) supported.add(name)
                }
                supported.sortedWith(compareBy<String> {
                    when {
                        it == MODEL_NAME -> 0
                        it == FALLBACK_MODEL_NAME -> 1
                        it.contains("flash") && !it.contains("preview") -> 2
                        it.contains("flash") -> 3
                        else -> 4
                    }
                }).take(5)
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo consultar la lista de modelos: ${e.message}")
            emptyList()
        }
    }

    @Volatile private var lastRequestError = "Error desconocido."

    private suspend fun callGeminiWithModel(
        modelName: String,
        apiKey: String,
        query: String,
        history: List<ChatMessage>
    ): AdisIntentResult? {
        val delays = listOf(700L)
        for (attempt in 0..1) {
            try {
                val url = "$BASE_URL/$modelName:generateContent"
                val requestBodyJson = JSONObject().apply {
                    val contentsArray = JSONArray()
                    val recentHistory = history.filterNot { it.sender == "user" && it.text.trim() == query.trim() }.takeLast(2)
                    for (msg in recentHistory) {
                        val role = if (msg.sender == "user") "user" else "model"
                        contentsArray.put(JSONObject().apply {
                            put("role", role)
                            put("parts", JSONArray().apply {
                                put(JSONObject().apply { put("text", msg.text) })
                            })
                        })
                    }
                    contentsArray.put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply { put("text", query) })
                        })
                    })
                    put("contents", contentsArray)

                    put("systemInstruction", JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply { put("text", SYSTEM_INSTRUCTION) })
                        })
                    })

                    // Búsqueda opcional: algunos modelos/claves rechazan google_search.
                    // Primero priorizar una respuesta funcional sin herramientas.
                    put("generationConfig", JSONObject().apply {
                        put("temperature", 0.2)
                        put("maxOutputTokens", 1800)
                        // Sin thinkingLevel: no todos los modelos lo admiten.
                    })
                }

                val mediaType = "application/json; charset=utf-8".toMediaType()
                val request = Request.Builder()
                    .url(url)
                    .header("x-goog-api-key", apiKey)
                    .post(requestBodyJson.toString().toRequestBody(mediaType))
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body?.string() ?: ""
                        val jsonResponse = JSONObject(responseBody)
                        val candidates = jsonResponse.optJSONArray("candidates")
                        if (candidates != null && candidates.length() > 0) {
                            val firstCandidate = candidates.getJSONObject(0)
                            val content = firstCandidate.optJSONObject("content")
                            val parts = content?.optJSONArray("parts")
                            val textOutput = (0 until (parts?.length() ?: 0)).mapNotNull { idx -> parts?.optJSONObject(idx)?.optString("text") }.filter { it.isNotBlank() }.joinToString("\n")
                            if (textOutput.isNotBlank()) {
                                return parseJsonResponse(textOutput)
                            }
                        }
                    } else {
                        val code = response.code
                        val responseError = response.body?.string().orEmpty()
                        lastRequestError = when (code) {
                            400 -> "Solicitud de búsqueda no admitida por el modelo. HTTP 400."
                            401, 403 -> "Clave de Gemini inválida o sin permisos. HTTP $code."
                            404 -> "Modelo de Gemini no disponible. HTTP 404."
                            429 -> "Se agotó la cuota de Gemini. HTTP 429."
                            503, 500, 504 -> "Gemini está temporalmente ocupado. HTTP $code."
                            else -> "Error de Gemini HTTP $code."
                        }
                        Log.w(TAG, "Gemini error HTTP $code modelo $modelName: ${responseError.take(400)}")
                        if (code == 400 || code == 404) lastRequestError += " ${responseError.take(220)}"
                        if (code in listOf(503, 429, 500, 504)) {
                            if (attempt < delays.size) {
                                delay(delays[attempt])
                                continue
                            }
                        } else {
                            return null
                        }
                    }
                }
            } catch (e: Exception) {
                lastRequestError = "Conexión con Gemini: ${e.javaClass.simpleName}: ${e.message ?: "sin detalle"}"
                Log.w(TAG, "Excepción llamando a Gemini con $modelName (intento $attempt): ${e.message}")
                if (attempt < delays.size) {
                    delay(delays[attempt])
                    continue
                }
            }
        }
        return null
    }

    private fun parseJsonResponse(rawText: String): AdisIntentResult {
        try {
            var cleaned = rawText.trim()
            if (cleaned.startsWith("```json")) {
                cleaned = cleaned.removePrefix("```json")
            }
            if (cleaned.startsWith("```")) {
                cleaned = cleaned.removePrefix("```")
            }
            if (cleaned.endsWith("```")) {
                cleaned = cleaned.removeSuffix("```")
            }
            cleaned = cleaned.trim()

            val json = JSONObject(cleaned.substring(cleaned.indexOf("{").coerceAtLeast(0), (cleaned.lastIndexOf("}") + 1).coerceAtLeast(cleaned.length.takeIf { cleaned.lastIndexOf("}") < 0 } ?: 0)))
            val tipoStr = json.optString("tipo", "pregunta").lowercase()
            val accionStr = json.optString("accion", "ninguna").lowercase()
            val contacto = if (json.isNull("contacto")) null else json.optString("contacto").takeIf { it.isNotBlank() }
            val mensaje = if (json.isNull("mensaje")) null else json.optString("mensaje").takeIf { it.isNotBlank() }
            val respuesta = json.optString("respuesta", "Entendido").trim()

            val tipo = when (tipoStr) {
                "comando" -> IntentType.COMANDO
                "solo_activacion" -> IntentType.SOLO_ACTIVACION
                else -> IntentType.PREGUNTA
            }

            val accion = when (accionStr) {
                "enviar_mensaje" -> ActionType.ENVIAR_MENSAJE
                "llamar", "llamar_normal" -> ActionType.LLAMADA_NORMAL
                "llamar_whatsapp" -> ActionType.LLAMADA_WHATSAPP
                "videollamar" -> ActionType.VIDEOLLAMAR
                "leer_mensajes" -> ActionType.LEER_MENSAJES
                "responder_mensaje" -> ActionType.RESPONDER_MENSAJE
                "abrir_chat" -> ActionType.ABRIR_CHAT
                "reproducir_audio" -> ActionType.REPRODUCIR_AUDIO
                "transcribir_audio" -> ActionType.TRANSCRIBIR_AUDIO
                else -> ActionType.NINGUNA
            }

            return AdisIntentResult(
                tipo = tipo,
                accion = accion,
                contacto = contacto,
                mensaje = mensaje,
                respuesta = respuesta
            )
        } catch (e: Exception) {
            Log.w(TAG, "Error parseando JSON de Gemini: ${e.message}. Texto: $rawText")
            return AdisIntentResult(
                tipo = IntentType.PREGUNTA,
                accion = ActionType.NINGUNA,
                respuesta = rawText.trim().take(1500)
            )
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

