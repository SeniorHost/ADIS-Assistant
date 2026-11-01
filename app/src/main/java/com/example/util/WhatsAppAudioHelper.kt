package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.example.BuildConfig
import com.example.data.api.GeminiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

object WhatsAppAudioHelper {

    private const val TAG = "WhatsAppAudioHelper"
    private const val PREFS_NAME = "adis_voice_prefs"
    private const val PREF_KEY_TREE_URI = "whatsapp_voice_tree_uri"
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun getPersistedTreeUri(context: Context): Uri? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uriStr = prefs.getString(PREF_KEY_TREE_URI, null) ?: return null
        return try {
            Uri.parse(uriStr)
        } catch (_: Exception) {
            null
        }
    }

    fun savePersistedTreeUri(context: Context, uri: Uri) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(PREF_KEY_TREE_URI, uri.toString()).apply()
    }

    fun hasVoiceNotesAccess(context: Context): Boolean {
        val uri = getPersistedTreeUri(context) ?: return false
        val permissions = context.contentResolver.persistedUriPermissions
        return permissions.any { it.uri == uri && it.isReadPermission }
    }

    suspend fun findRecentOpusFile(
        context: Context,
        targetTimestamp: Long = System.currentTimeMillis()
    ): DocumentFile? = withContext(Dispatchers.IO) {
        val treeUri = getPersistedTreeUri(context) ?: return@withContext null
        val rootDoc = try {
            DocumentFile.fromTreeUri(context, treeUri)
        } catch (e: Exception) {
            Log.e(TAG, "Error accediendo a root treeUri: ${e.message}")
            null
        } ?: return@withContext null

        val candidateFiles = mutableListOf<DocumentFile>()
        searchOpusRecursive(rootDoc, candidateFiles, maxDepth = 3)

        if (candidateFiles.isEmpty()) return@withContext null

        // Filtrar archivos .opus cuyo lastModified esté dentro de ±60 segundos o el más reciente
        val toleranceMs = 60_000L
        val closeMatches = candidateFiles.filter { file: DocumentFile ->
            val modified = file.lastModified()
            modified > 0 && Math.abs(modified - targetTimestamp) <= toleranceMs
        }

        // A unique timestamp match is necessary but still not sufficient to prove sender.
        // Until a reliable sender-to-file association exists, refuse automatic selection.
        if (closeMatches.isNotEmpty()) {
            Log.w(TAG, "Audio candidato encontrado, pero no se puede verificar el remitente")
        }

        // A timestamp alone cannot prove the sender. Do not fall back to an unrelated file.
        null
    }

    private fun searchOpusRecursive(
        dir: DocumentFile,
        output: MutableList<DocumentFile>,
        maxDepth: Int
    ) {
        if (maxDepth <= 0 || !dir.isDirectory) return
        val list: Array<DocumentFile> = try { dir.listFiles() } catch (_: Exception) { emptyArray<DocumentFile>() }
        for (item in list) {
            if (item.isDirectory) {
                searchOpusRecursive(item, output, maxDepth - 1)
            } else if (item.isFile) {
                val name = item.name?.lowercase() ?: ""
                if (name.endsWith(".opus") || name.endsWith(".ogg") || name.endsWith(".m4a")) {
                    output.add(item)
                }
            }
        }
    }

    suspend fun transcribeAudioFile(
        context: Context,
        file: DocumentFile,
        customApiKey: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        val wait = com.example.data.api.GeminiQuota.cooldown.remainingSeconds()
        if (wait > 0) return@withContext Result.failure(Exception("Cuota agotada (HTTP 429). Reintenta la transcripción en $wait segundos."))
        try {
            val bytes = context.contentResolver.openInputStream(file.uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(Exception("No se pudo leer el archivo de audio"))

            val base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val apiKey = if (!customApiKey.isNullOrBlank()) {
                customApiKey
            } else {
                try { BuildConfig.GEMINI_API_KEY } catch (_: Throwable) { "" }
            }

            if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
                return@withContext Result.failure(Exception("Falta API Key de Gemini"))
            }

            val models = listOf("gemini-2.5-flash", "gemini-3.5-flash", "gemini-3.1-flash-lite-preview")
            var lastError: Exception? = null

            for (model in models) {
                try {
                    val url = "$BASE_URL/$model:generateContent"
                    val requestBody = JSONObject().apply {
                        val contents = JSONArray().apply {
                            val item = JSONObject().apply {
                                val parts = JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("inline_data", JSONObject().apply {
                                            put("mime_type", "audio/ogg")
                                            put("data", base64Data)
                                        })
                                    })
                                    put(JSONObject().apply {
                                        put("text", "Transcribe este audio en español. Devuelve solo el texto sin comentarios adicionales.")
                                    })
                                }
                                put("parts", parts)
                            }
                            put(item)
                        }
                        put("contents", contents)
                    }

                    val mediaType = "application/json; charset=utf-8".toMediaType()
                    val req = Request.Builder()
                        .url(url)
                        .header("x-goog-api-key", apiKey)
                        .post(requestBody.toString().toRequestBody(mediaType))
                        .build()

                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.code == 429) {
                            val seconds = com.example.data.api.GeminiQuota.cooldown.record429(resp.header("Retry-After"))
                            return@withContext Result.failure(Exception("Cuota agotada (HTTP 429). Reintenta la transcripción en $seconds segundos."))
                        }
                        if (resp.code == 401 || resp.code == 403) return@withContext Result.failure(Exception(com.example.data.api.OnlineQueryPolicy.httpError(resp.code)))
                        if (resp.isSuccessful) {
                            val body = resp.body?.string() ?: ""
                            val json = JSONObject(body)
                            val candidates = json.optJSONArray("candidates")
                            if (candidates != null && candidates.length() > 0) {
                                val content = candidates.getJSONObject(0).optJSONObject("content")
                                val text = content?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")?.trim() ?: ""
                                if (text.isNotBlank()) {
                                    return@withContext Result.success(text)
                                }
                            }
                        } else {
                            Log.w(TAG, "Error transcribiendo con $model: HTTP ${resp.code}")
                        }
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    lastError = Exception("No se pudo conectar con el proveedor de transcripción.")
                    Log.w(TAG, "No se pudo conectar con el proveedor de transcripción.")
                }
            }

            Result.failure(lastError ?: Exception("No se pudo transcribir el audio"))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.failure(Exception("No se pudo leer o transcribir el audio. Revisa el acceso al archivo y la conexión."))
        }
    }
}
