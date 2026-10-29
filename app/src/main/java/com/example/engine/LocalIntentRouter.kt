package com.example.engine

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.AlarmClock as AndroidAlarmClock
import android.util.Log
import com.example.data.local.AdisDatabase
import com.example.data.model.ActionType
import com.example.data.model.AdisIntentResult
import com.example.data.model.IntentType
import com.example.data.model.Memory
import com.example.data.model.Reminder
import com.example.data.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.LinkedHashMap
import java.util.Locale
import kotlin.math.min

class LocalIntentRouter(private val context: Context) {

    private val db = AdisDatabase.getInstance(context)
    private val intentsList = mutableListOf<IntentDefinition>()

    init {
        loadCommands()
    }

    private data class IntentDefinition(
        val id: String,
        val phrases: List<String>,
        val responses: List<String>
    )

    private fun loadCommands() {
        try {
            val inputStream = context.assets.open("commands.json")
            val jsonString = inputStream.bufferedReader().use { it.readText() }
            val jsonObject = JSONObject(jsonString)
            val jsonArray = jsonObject.getJSONArray("intents")
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val id = obj.getString("id")
                val phrasesArray = obj.getJSONArray("phrases")
                val phrases = mutableListOf<String>()
                for (j in 0 until phrasesArray.length()) {
                    phrases.add(normalize(phrasesArray.getString(j)))
                }
                val responsesArray = obj.getJSONArray("responses")
                val responses = mutableListOf<String>()
                for (j in 0 until responsesArray.length()) {
                    responses.add(responsesArray.getString(j))
                }
                intentsList.add(IntentDefinition(id, phrases, responses))
            }
        } catch (e: Exception) {
            Log.e("LocalIntentRouter", "Error loading commands.json", e)
        }
    }

    companion object {
        private val geminiCache = object : LinkedHashMap<String, Pair<String, Long>>(200, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, Long>>): Boolean {
                return size > 200
            }
        }

        fun getCachedGemini(query: String): String? {
            val entry = geminiCache[query] ?: return null
            if (System.currentTimeMillis() - entry.second > 24 * 3600 * 1000L) {
                geminiCache.remove(query)
                return null
            }
            return entry.first
        }

        fun putCachedGemini(query: String, response: String) {
            geminiCache[query] = Pair(response, System.currentTimeMillis())
        }
    }

    fun normalize(input: String): String {
        val nfd = Normalizer.normalize(input, Normalizer.Form.NFD)
        val ascii = Regex("\\p{InCombiningDiacriticalMarks}+").replace(nfd, "")
        val lower = ascii.lowercase(Locale.ROOT)
        val cleaned = lower.replace(Regex("[^a-z0-9\\s%]"), " ")
        val substituted = cleaned
            .replace(Regex("\\bpa\\b"), "para")
            .replace(Regex("\\bpa'\\b"), "para")
            .replace(Regex("\\bta\\b"), "esta")
            .replace(Regex("\\bonde\\b"), "donde")
            .replace(Regex("\\bq\\b"), "que")
            .replace(Regex("\\bxq\\b"), "por que")
            .replace(Regex("\\btamos\\b"), "estamos")
            .replace(Regex("\\baltiro\\b"), "ahora")
            .replace(Regex("\\bcachai\\b"), "entiendes")
        return substituted.replace(Regex("\\s+"), " ").trim()
    }

    suspend fun route(rawQuery: String): AdisIntentResult? = withContext(Dispatchers.IO) {
        val query = normalize(rawQuery)
        val words = query.split(" ")

        if (words.size > 12) {
            return@withContext null
        }

        if (query.startsWith("recuerda que ") || query.startsWith("guarda que ")) {
            val content = rawQuery.removePrefix("recuerda que ").removePrefix("guarda que ").trim()
            if (content.isNotBlank()) {
                db.memoryDao().insert(Memory(key = "manual", value = content))
                return@withContext AdisIntentResult(
                    tipo = IntentType.COMANDO,
                    accion = ActionType.NINGUNA,
                    respuesta = "Guardado",
                    confidence = 1.0f
                )
            }
        }

        if (query.contains("que te dije de") || query.contains("que recuerdas de") || query.contains("que sabes de")) {
            val memories = db.memoryDao().getAllList()
            if (memories.isEmpty()) {
                return@withContext AdisIntentResult(
                    tipo = IntentType.PREGUNTA,
                    accion = ActionType.NINGUNA,
                    respuesta = "Sin recuerdos guardados",
                    confidence = 1.0f
                )
            } else {
                val match = memories.lastOrNull()
                return@withContext AdisIntentResult(
                    tipo = IntentType.PREGUNTA,
                    accion = ActionType.NINGUNA,
                    respuesta = "${match?.value}",
                    confidence = 1.0f
                )
            }
        }

        if (query.startsWith("llamame ") || query.startsWith("mi nombre es ")) {
            val name = rawQuery.removePrefix("llamame ").removePrefix("mi nombre es ").trim()
            if (name.isNotBlank()) {
                val current = db.userProfileDao().getProfile() ?: UserProfile()
                db.userProfileDao().saveProfile(current.copy(nickname = name, userName = name))
                return@withContext AdisIntentResult(
                    tipo = IntentType.COMANDO,
                    accion = ActionType.NINGUNA,
                    respuesta = "Listo, $name",
                    confidence = 1.0f
                )
            }
        }

        if (query.startsWith("recuérdame ") || query.startsWith("recuérdame que ")) {
            val reminderText = rawQuery.removePrefix("recuérdame que ").removePrefix("recuérdame ").trim()
            val dueDate = System.currentTimeMillis() + 3600 * 1000L
            db.reminderDao().insert(Reminder(text = reminderText, dateTime = dueDate))
            return@withContext AdisIntentResult(
                tipo = IntentType.COMANDO,
                accion = ActionType.NINGUNA,
                respuesta = "Recordatorio guardado",
                confidence = 1.0f
            )
        }

        if (query.startsWith("abre ") || query.startsWith("inicia ")) {
            val appName = rawQuery.removePrefix("abre ").removePrefix("inicia ").trim()
            val pkg = resolveAppPackage(appName)
            if (pkg != null) {
                return@withContext AdisIntentResult(
                    tipo = IntentType.COMANDO,
                    accion = ActionType.ABRIR_APP,
                    mensaje = pkg,
                    respuesta = "Abriendo $appName",
                    confidence = 0.95f
                )
            } else {
                return@withContext AdisIntentResult(
                    tipo = IntentType.COMANDO,
                    accion = ActionType.ABRIR_APP,
                    respuesta = "No encontré la app",
                    confidence = 0.9f
                )
            }
        }

        if (query.startsWith("cuanto es ") || query.contains(" + ") || query.contains(" - ") || query.contains(" * ") || query.contains(" / ") || query.contains(" por ") || query.contains(" mas ")) {
            val calcResult = evaluateMath(rawQuery)
            if (calcResult != null) {
                return@withContext AdisIntentResult(
                    tipo = IntentType.PREGUNTA,
                    accion = ActionType.NINGUNA,
                    respuesta = "Es $calcResult",
                    confidence = 0.95f
                )
            }
        }

        for (intent in intentsList) {
            for (phrase in intent.phrases) {
                val matchesWord = query == phrase ||
                        query.startsWith("$phrase ") ||
                        query.endsWith(" $phrase") ||
                        query.contains(" $phrase ")

                if (matchesWord) {
                    var resp = intent.responses.random()
                    if (resp.contains("{TIME}")) {
                        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                        resp = resp.replace("{TIME}", timeStr)
                    }
                    if (resp.contains("{DATE}")) {
                        val dateStr = SimpleDateFormat("EEEE d 'de' MMMM", Locale.forLanguageTag("es-CL")).format(Date())
                        resp = resp.replace("{DATE}", dateStr)
                    }
                    return@withContext AdisIntentResult(
                        tipo = IntentType.PREGUNTA,
                        accion = ActionType.NINGUNA,
                        respuesta = resp,
                        confidence = 0.9f
                    )
                }
            }
        }

        return@withContext null
    }

    private fun resolveAppPackage(appName: String): String? {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(0)
        val normalizedTarget = normalize(appName)
        var bestMatchPkg: String? = null
        var minDistance = Int.MAX_VALUE

        for (app in apps) {
            val label = app.loadLabel(pm).toString()
            val normLabel = normalize(label)
            val dist = levenshtein(normalizedTarget, normLabel)
            if (dist < minDistance && dist <= 3) {
                minDistance = dist
                bestMatchPkg = app.packageName
            }
        }
        return bestMatchPkg
    }

    private fun levenshtein(lhs: CharSequence, rhs: CharSequence): Int {
        val lhsLength = lhs.length
        val rhsLength = rhs.length
        var cost = IntArray(lhsLength + 1) { it }
        var newCost = IntArray(lhsLength + 1) { 0 }

        for (i in 1..rhsLength) {
            newCost[0] = i
            for (j in 1..lhsLength) {
                val match = if (lhs[j - 1] == rhs[i - 1]) 0 else 1
                newCost[j] = min(min(cost[j] + 1, newCost[j - 1] + 1), cost[j - 1] + match)
            }
            val swap = cost
            cost = newCost
            newCost = swap
        }
        return cost[lhsLength]
    }

    private fun evaluateMath(expression: String): String? {
        try {
            val clean = expression.lowercase(Locale.ROOT)
                .replace("cuanto es", "")
                .replace("por", "*")
                .replace("mas", "+")
                .replace("menos", "-")
                .replace("entre", "/")
                .trim()
            if (clean.contains("+")) {
                val parts = clean.split("+").map { it.trim().toDoubleOrNull() ?: 0.0 }
                return parts.sum().toString()
            } else if (clean.contains("-")) {
                val parts = clean.split("-").map { it.trim().toDoubleOrNull() ?: 0.0 }
                if (parts.size >= 2) return (parts[0] - parts[1]).toString()
            } else if (clean.contains("*")) {
                val parts = clean.split("*").map { it.trim().toDoubleOrNull() ?: 1.0 }
                var prod = 1.0
                parts.forEach { prod *= it }
                return prod.toString()
            } else if (clean.contains("/")) {
                val parts = clean.split("/").map { it.trim().toDoubleOrNull() ?: 1.0 }
                if (parts.size >= 2 && parts[1] != 0.0) return (parts[0] / parts[1]).toString()
            }
        } catch (_: Exception) {}
        return null
    }

    fun executePhoneAction(action: ActionType, data: String?): Boolean {
        try {
            when (action) {
                ActionType.ABRIR_APP -> {
                    if (!data.isNullOrBlank()) {
                        val intent = context.packageManager.getLaunchIntentForPackage(data)
                        if (intent != null) {
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                            return true
                        }
                    }
                }
                ActionType.LINTERNA -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                        val cameraId = cameraManager?.cameraIdList?.firstOrNull()
                        if (cameraId != null) {
                            cameraManager.setTorchMode(cameraId, true)
                            return true
                        }
                    }
                }
                ActionType.ALARMA -> {
                    val intent = Intent(AndroidAlarmClock.ACTION_SET_ALARM).apply {
                        putExtra(AndroidAlarmClock.EXTRA_MESSAGE, "Alarma de Adis")
                        putExtra(AndroidAlarmClock.EXTRA_HOUR, 7)
                        putExtra(AndroidAlarmClock.EXTRA_MINUTES, 0)
                        putExtra(AndroidAlarmClock.EXTRA_SKIP_UI, true)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                    return true
                }
                ActionType.BUSCAR_WEB -> {
                    if (!data.isNullOrBlank()) {
                        val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                            putExtra(android.app.SearchManager.QUERY, data)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                        return true
                    }
                }
                else -> {}
            }
        } catch (e: Exception) {
            Log.e("LocalIntentRouter", "Error executing phone action $action", e)
        }
        return false
    }
}
