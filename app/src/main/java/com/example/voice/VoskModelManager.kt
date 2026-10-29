package com.example.voice

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import android.util.Log
import com.example.AdisApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

sealed class VoskModelStatus {
    object NotDownloaded : VoskModelStatus()
    data class Paused(val downloadedBytes: Long, val totalBytes: Long) : VoskModelStatus()
    data class Downloading(
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speed: String,
        val eta: String
    ) : VoskModelStatus()
    data class Retrying(val attempt: Int, val maxAttempts: Int) : VoskModelStatus()
    data class Extracting(val progressPercent: Int) : VoskModelStatus()
    object Verifying : VoskModelStatus()
    object Ready : VoskModelStatus()
    data class Error(val message: String) : VoskModelStatus()
}

data class ModelInfo(val name: String, val sizeMb: Long, val path: String, val valid: Boolean)

object VoskModelManager {
    private const val TAG = "VoskModelManager"
    private const val PREFS_NAME = "adis_voice_prefs"
    private const val KEY_MODEL = "active_model"
    private const val KEY_INCOMPATIBLE = "incompatible_models"
    private const val MB = 1024L * 1024L
    private val RETRY_DELAYS_MS = longArrayOf(2000L, 5000L, 10000L)

    enum class ModelType(val dirName: String, val url: String, val sizeMb: Long, val minValidMb: Long) {
        SMALL("vosk-model-small-es-0.42", "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip", 45L, 20L),
        HIGH("vosk-model-es-0.42", "https://alphacephei.com/vosk/models/vosk-model-es-0.42.zip", 1400L, 300L)
    }

    private val _status = MutableStateFlow<VoskModelStatus>(VoskModelStatus.NotDownloaded)
    val status: StateFlow<VoskModelStatus> = _status.asStateFlow()

    private val _downloadingType = MutableStateFlow<ModelType?>(null)
    val downloadingType: StateFlow<ModelType?> = _downloadingType.asStateFlow()

    private val _installedTypes = MutableStateFlow<Set<ModelType>>(emptySet())
    val installedTypes: StateFlow<Set<ModelType>> = _installedTypes.asStateFlow()

    private val _selectedType = MutableStateFlow<ModelType?>(null)
    val selectedType: StateFlow<ModelType?> = _selectedType.asStateFlow()

    private val _incompatibleTypes = MutableStateFlow<Set<ModelType>>(emptySet())
    val incompatibleTypes: StateFlow<Set<ModelType>> = _incompatibleTypes.asStateFlow()

    /** Se invoca cuando un modelo nuevo quedó instalado y verificado (AdisApplication reinicia el servicio). */
    @Volatile
    var onModelInstalled: (() -> Unit)? = null

    @Volatile private var downloadJob: Job? = null
    @Volatile private var activeType: ModelType? = null
    @Volatile private var currentConn: HttpURLConnection? = null

    fun isBusy(): Boolean = downloadJob?.isActive == true

    // ---------- Rutas y preferencias ----------
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun modelDir(context: Context, type: ModelType) = File(context.filesDir, type.dirName)
    private fun partFile(context: Context, type: ModelType) = File(context.filesDir, "${type.dirName}.part")
    private fun zipFile(context: Context, type: ModelType) = File(context.filesDir, "${type.dirName}.zip")
    private fun tmpDir(context: Context, type: ModelType) = File(context.filesDir, "vosk_tmp_${type.dirName}")
    private fun stagingDir(context: Context, type: ModelType) = File(context.filesDir, "${type.dirName}.new")

    private fun savedType(context: Context): ModelType? {
        val name = prefs(context).getString(KEY_MODEL, null) ?: return null
        return ModelType.values().firstOrNull { it.dirName == name }
    }

    fun partialBytes(context: Context, type: ModelType): Long {
        val part = partFile(context, type)
        if (part.exists()) return part.length()
        val zip = zipFile(context, type)
        if (zip.exists()) return zip.length()
        return 0L
    }

    private fun partialType(context: Context): ModelType? =
        ModelType.values().firstOrNull { partialBytes(context, it) > 0L }

    fun findMissingModelFile(dir: File): String? {
        if (!dir.exists()) return "no existe la carpeta del modelo"
        if (!File(dir, "am/final.mdl").isFile) return "falta am/final.mdl"
        if (!File(dir, "conf/model.conf").isFile) return "falta conf/model.conf"
        if (!File(dir, "graph").isDirectory) return "falta graph/"
        return null
    }

    fun isModelValid(dir: File): Boolean = VoskDownloadLogic.isModelValid(dir)

    fun setModelIncompatible(context: Context, type: ModelType, incompatible: Boolean) {
        val current = _incompatibleTypes.value.toMutableSet()
        if (incompatible) {
            current.add(type)
        } else {
            current.remove(type)
        }
        val names = current.map { it.name }.toSet()
        prefs(context).edit().putStringSet(KEY_INCOMPATIBLE, names).apply()
        _incompatibleTypes.value = current
    }

    private fun refreshStateFlows(context: Context) {
        val installed = ModelType.values().filter { isModelValid(modelDir(context, it)) }.toSet()
        _installedTypes.value = installed

        val saved = savedType(context)
        val selected = if (saved != null && saved in installed) saved else installed.firstOrNull()
        if (selected != null && selected != saved) {
            prefs(context).edit().putString(KEY_MODEL, selected.dirName).apply()
        }
        _selectedType.value = selected

        val rawIncompat = prefs(context).getStringSet(KEY_INCOMPATIBLE, emptySet()) ?: emptySet()
        _incompatibleTypes.value = rawIncompat.mapNotNull { name ->
            try { ModelType.valueOf(name) } catch (_: Exception) { null }
        }.toSet()
    }

    // ---------- Estado ----------
    /**
     * Revisa el estado real en disco. NO toca el estado si hay una descarga en curso.
     * También adopta modelos descargados por versiones anteriores de la app (sin preferencia guardada).
     */
    fun checkModelStatus(context: Context) {
        refreshStateFlows(context)
        if (isBusy()) return
        val selected = _selectedType.value
        if (selected != null) {
            _status.value = VoskModelStatus.Ready
            return
        }
        val partial = partialType(context)
        _status.value = if (partial != null) {
            val bytes = partialBytes(context, partial)
            VoskModelStatus.Paused(bytes, partial.sizeMb * MB)
        } else {
            VoskModelStatus.NotDownloaded
        }
    }

    fun getModelDirectory(context: Context): File {
        val saved = savedType(context)
        if (saved != null && isModelValid(modelDir(context, saved))) return modelDir(context, saved)
        val any = ModelType.values().firstOrNull { isModelValid(modelDir(context, it)) }
        return modelDir(context, any ?: saved ?: ModelType.SMALL)
    }

    fun hasPartialDownload(context: Context): Boolean = partialType(context) != null

    fun getModelInfo(context: Context): ModelInfo? {
        val dir = getModelDirectory(context)
        if (!dir.exists()) return null
        val valid = isModelValid(dir)
        return ModelInfo(dir.name, VoskDownloadLogic.dirSize(dir) / MB, dir.absolutePath, valid)
    }

    // ---------- Acciones públicas ----------
    fun selectModel(context: Context, type: ModelType) {
        if (isModelValid(modelDir(context, type))) {
            val prev = _selectedType.value
            prefs(context).edit().putString(KEY_MODEL, type.dirName).apply()
            _selectedType.value = type
            refreshStateFlows(context)
            if (prev != type) {
                try { onModelInstalled?.invoke() } catch (e: Exception) { Log.w(TAG, "onModelInstalled falló: ${e.message}") }
            }
        }
    }

    fun resumeDownload(context: Context, type: ModelType = partialType(context) ?: ModelType.SMALL) {
        downloadModel(context, type)
    }

    fun downloadModel(context: Context, type: ModelType, allowMobileData: Boolean = false) {
        if (isBusy()) return
        if (type == ModelType.HIGH && !isOnWifi(context) && !allowMobileData) {
            _status.value = VoskModelStatus.Error("El modelo de alta precisión requiere Wi-Fi.")
            return
        }
        val appCtx = context.applicationContext
        val app = appCtx as AdisApplication
        activeType = type
        _downloadingType.value = type
        downloadJob = app.applicationScope.launch(Dispatchers.IO) {
            try {
                runDownload(appCtx, type, allowMobileData)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error en descarga del modelo: ${e.message}", e)
                _status.value = VoskModelStatus.Error(humanMessage(e))
            } finally {
                activeType = null
                _downloadingType.value = null
                currentConn = null
            }
        }
    }

    fun cancelDownload(context: Context) {
        val type = activeType
        downloadJob?.cancel()
        try { currentConn?.disconnect() } catch (_: Exception) {}
        val types = if (type != null) listOf(type) else ModelType.values().toList()
        for (t in types) {
            partFile(context, t).delete()
            zipFile(context, t).delete()
            tmpDir(context, t).deleteRecursively()
            stagingDir(context, t).deleteRecursively()
        }
        downloadJob = null
        activeType = null
        _downloadingType.value = null
        _status.value = VoskModelStatus.NotDownloaded
        checkModelStatus(context)
    }

    fun repairModel(context: Context, type: ModelType) {
        deleteModel(context, type)
        downloadModel(context, type)
    }

    fun deleteModel(context: Context, type: ModelType) {
        if (activeType == type) cancelDownload(context)
        modelDir(context, type).deleteRecursively()
        partFile(context, type).delete()
        zipFile(context, type).delete()
        tmpDir(context, type).deleteRecursively()
        stagingDir(context, type).deleteRecursively()
        val wasSaved = (savedType(context) == type)
        if (wasSaved) {
            prefs(context).edit().remove(KEY_MODEL).apply()
        }
        refreshStateFlows(context)
        val remaining = _installedTypes.value
        if (wasSaved) {
            val next = remaining.firstOrNull()
            if (next != null) {
                selectModel(context, next)
                _status.value = VoskModelStatus.Ready
            } else {
                _selectedType.value = null
                _status.value = VoskModelStatus.NotDownloaded
                try { onModelInstalled?.invoke() } catch (e: Exception) { Log.w(TAG, "onModelInstalled falló: ${e.message}") }
            }
        } else {
            if (remaining.isEmpty()) {
                _status.value = VoskModelStatus.NotDownloaded
            }
        }
        checkModelStatus(context)
    }

    // ---------- Descarga ----------
    private suspend fun runDownload(context: Context, type: ModelType, allowMobileData: Boolean) {
        val zip = zipFile(context, type)
        val part = partFile(context, type)

        if (!zip.exists()) {
            val stat = StatFs(context.filesDir.path)
            val freeBytes = stat.availableBlocksLong * stat.blockSizeLong
            val already = if (part.exists()) part.length() else 0L
            val needed = (type.sizeMb * MB * 2.5).toLong() - already
            if (freeBytes < needed) {
                _status.value = VoskModelStatus.Error(
                    "Necesitas ${needed / MB} MB libres y tienes ${freeBytes / MB} MB."
                )
                return
            }
            if (type == ModelType.HIGH && !isOnWifi(context) && !allowMobileData) {
                _status.value = VoskModelStatus.Error("El modelo de alta precisión requiere Wi-Fi.")
                return
            }

            _status.value = VoskModelStatus.Downloading(0, already, type.sizeMb * MB, "0.0 MB/s", "Calculando...")
            var attempt = 0
            while (true) {
                try {
                    downloadOnce(context, type)
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    attempt++
                    Log.w(TAG, "Fallo de descarga (intento $attempt): ${e.message}")
                    if (attempt > RETRY_DELAYS_MS.size) throw e
                    _status.value = VoskModelStatus.Retrying(attempt, RETRY_DELAYS_MS.size)
                    delay(RETRY_DELAYS_MS[attempt - 1])
                }
            }
        }
        extractAndInstall(context, type)
    }

    private suspend fun downloadOnce(context: Context, type: ModelType) {
        val part = partFile(context, type)
        var resumeFrom = if (part.exists()) part.length() else 0L
        val conn = URL(type.url).openConnection() as HttpURLConnection
        currentConn = conn
        try {
            conn.connectTimeout = 20000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Adis-Android")
            if (resumeFrom > 0) conn.setRequestProperty("Range", "bytes=$resumeFrom-")
            conn.connect()

            var total: Long
            val code = conn.responseCode
            when (code) {
                HttpURLConnection.HTTP_OK -> {
                    // El servidor ignoró Range: empezar de cero.
                    if (resumeFrom > 0) {
                        part.delete()
                        resumeFrom = 0L
                    }
                    total = conn.contentLengthLong
                }
                HttpURLConnection.HTTP_PARTIAL -> {
                    val range = VoskDownloadLogic.parseContentRange(conn.getHeaderField("Content-Range"))
                    if (range == null || range.first != resumeFrom) {
                        part.delete()
                        throw IOException("Reanudación inválida, reiniciando la descarga")
                    }
                    total = range.second
                }
                416 -> {
                    part.delete()
                    throw IOException("Archivo parcial inválido, reiniciando la descarga")
                }
                else -> throw IOException("Error del servidor (HTTP $code)")
            }

            val totalKnown = total > 0
            if (!totalKnown) total = type.sizeMb * MB

            FileOutputStream(part, resumeFrom > 0).use { out ->
                conn.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = resumeFrom
                    var lastTime = System.currentTimeMillis()
                    var lastBytes = downloaded
                    var speed = 0.0
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        downloaded += n
                        val now = System.currentTimeMillis()
                        if (now - lastTime >= 250) {
                            currentCoroutineContext().ensureActive()
                            val instant = (downloaded - lastBytes) / ((now - lastTime) / 1000.0)
                            speed = if (speed == 0.0) instant else speed * 0.7 + instant * 0.3
                            val denom = maxOf(total, downloaded)
                            val etaSeconds = if (speed > 1024.0) ((denom - downloaded) / speed).toLong() else -1L
                            _status.value = VoskModelStatus.Downloading(
                                VoskDownloadLogic.percent(downloaded, total),
                                downloaded,
                                denom,
                                VoskDownloadLogic.formatSpeed(speed),
                                VoskDownloadLogic.formatEta(etaSeconds)
                            )
                            lastTime = now
                            lastBytes = downloaded
                        }
                    }
                    if (totalKnown && downloaded < total) throw IOException("Descarga incompleta")
                }
            }
        } finally {
            try { conn.disconnect() } catch (_: Exception) {}
        }

        val zip = zipFile(context, type)
        if (zip.exists()) zip.delete()
        if (!part.renameTo(zip)) throw IOException("No se pudo guardar el archivo descargado")
    }

    // ---------- Extracción e instalación ----------
    private suspend fun extractAndInstall(context: Context, type: ModelType) {
        val zip = zipFile(context, type)
        val tmp = tmpDir(context, type)
        val staging = stagingDir(context, type)
        var installed = false
        val prevSelected = _selectedType.value
        try {
            _status.value = VoskModelStatus.Extracting(0)
            tmp.deleteRecursively()
            staging.deleteRecursively()
            tmp.mkdirs()

            val job = currentCoroutineContext()[Job]
            VoskDownloadLogic.unzipSafely(
                zip, tmp,
                checkCancelled = { job?.ensureActive() },
                onProgress = { p -> _status.value = VoskModelStatus.Extracting(p) }
            )

            _status.value = VoskModelStatus.Verifying
            val root = VoskDownloadLogic.findModelRoot(tmp)
                ?: throw IOException("Modelo dañado: faltan archivos. Vuelve a descargarlo.")
            if (!root.renameTo(staging)) {
                root.copyRecursively(staging, overwrite = true)
            }
            val missing = findMissingModelFile(staging)
            if (missing != null || !isModelValid(staging) || VoskDownloadLogic.dirSize(staging) < type.minValidMb * MB) {
                val detail = missing ?: "archivos incompletos"
                throw IOException("Modelo dañado: $detail. Vuelve a descargarlo.")
            }

            val target = modelDir(context, type)
            target.deleteRecursively()
            if (!staging.renameTo(target)) throw IOException("No se pudo instalar el modelo")

            val currentSaved = savedType(context)
            val currentValid = currentSaved != null && isModelValid(modelDir(context, currentSaved))
            if (!currentValid) {
                prefs(context).edit().putString(KEY_MODEL, type.dirName).apply()
            }
            zip.delete()
            installed = true
            _status.value = VoskModelStatus.Ready
            refreshStateFlows(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            zip.delete() // un zip malo no sirve para reintentar
            throw e
        } finally {
            tmp.deleteRecursively()
            staging.deleteRecursively()
        }
        if (installed && _selectedType.value != prevSelected) {
            try { onModelInstalled?.invoke() } catch (e: Exception) { Log.w(TAG, "onModelInstalled falló: ${e.message}") }
        }
    }

    // ---------- Utilidades ----------
    private fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun humanMessage(e: Exception): String = when {
        e is UnknownHostException -> "Sin conexión a internet."
        e is SocketTimeoutException -> "La conexión tardó demasiado. Intenta de nuevo."
        e is SecurityException -> "El archivo del modelo no es válido."
        e.message?.contains("No space", ignoreCase = true) == true ||
            e.message?.contains("ENOSPC", ignoreCase = true) == true -> "No queda espacio en el teléfono."
        else -> e.message ?: "Error desconocido"
    }
}
