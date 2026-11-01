package com.example.service

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.util.WakeWordMatchResult
import com.example.util.WakeWordMatcher
import com.example.util.WakeCalibration
import com.example.voice.VoskModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

class WakeWordForegroundService : Service() {

    companion object {
        private const val TAG = "WakeWordService"
        const val CHANNEL_ID = "channel_wake_word_adis"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.example.service.START"
        const val ACTION_STOP = "com.example.service.STOP"
        const val ACTION_WAKE_WORD_DETECTED = "com.example.service.WAKE_WORD_DETECTED"
        const val EXTRA_DETECTED_COMMAND = "extra_detected_command"
        const val EXTRA_JUST_ACTIVATED = "extra_just_activated"

        private const val SAMPLE_RATE = 16000

        private val _isServiceRunning = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

        private val _listeningState = MutableStateFlow("Detenido")
        val listeningState: StateFlow<String> = _listeningState.asStateFlow()

        private val _lastHeardText = MutableStateFlow("Ninguno")
        val lastHeardText: StateFlow<String> = _lastHeardText.asStateFlow()

        val isCapturingAudio = MutableStateFlow(false)
        val lastWakeDetectionTime = MutableStateFlow(0L)
        val lastWakeDetectionPhrase = MutableStateFlow("")
        val wakeDetectionCount = MutableStateFlow(0)
        val restartCount = MutableStateFlow(0)
        val modelLoadMs = MutableStateFlow(0L)
        
        data class HeardEntry(val text: String, val timeMillis: Long, val activated: Boolean, val reason: String)
        val recentHeardEntries = MutableStateFlow<List<HeardEntry>>(emptyList())

        private val _lastErrorCode = MutableStateFlow("Ninguno")
        val lastErrorCode: StateFlow<String> = _lastErrorCode.asStateFlow()

        private val _loadedModelLabel = MutableStateFlow("Ninguno")
        val loadedModelLabel: StateFlow<String> = _loadedModelLabel.asStateFlow()

        private val _audioLevel = MutableStateFlow(0f)
        val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

        @Volatile
        private var instance: WakeWordForegroundService? = null

        fun startService(context: Context): Boolean {
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = ACTION_START
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                return true
            } catch (e: Exception) {
                Log.w(TAG, "Android rechazó iniciar el servicio de micrófono")
                _lastErrorCode.value = "Android no permitió iniciar el micrófono. Abre ADIS y revisa sus permisos."
                return false
            }
        }

        private data class CommandRequest(val onText: (String) -> Unit, val onError: (String) -> Unit, val onReady: () -> Unit)
        private var queuedCommand: CommandRequest? = null

        fun listenForCommand(context: Context, onText: (String) -> Unit, onError: (String) -> Unit, onReady: () -> Unit = {}): Boolean {
            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                onError("Falta permiso de micrófono. Abre ADIS y concédelo en el diagnóstico.")
                return false
            }
            if (!VoskModelManager.isModelValid(VoskModelManager.getModelDirectory(context))) {
                onError("Falta el modelo Vosk offline. Descárgalo desde Ajustes una vez; después no requiere Internet.")
                return false
            }
            val request = CommandRequest(onText, onError, onReady)
            val service = instance
            if (service != null && _isServiceRunning.value && !service.isDestroyed) {
                service.beginCommand(request)
                return true
            }
            queuedCommand = request
            if (!startService(context)) {
                queuedCommand = null
                onError(_lastErrorCode.value)
                return false
            }
            return true
        }

        fun cancelCommandListening() {
            queuedCommand = null
            instance?.cancelCommand()
        }

        fun stopService(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java)
            try {
                context.stopService(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Error deteniendo WakeWordForegroundService: ${e.message}", e)
            }
        }

        /**
         * Pausa la captura de Vosk mientras Adis habla por TTS o se usa el micrófono manual,
         * liberando el AudioRecord.
         */
        fun pauseListening(reason: String) {
            instance?.let { service ->
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    service.pauseListeningInternal(reason)
                } else {
                    service.mainHandler.post { service.pauseListeningInternal(reason) }
                }
            }
        }

        /**
         * Reanuda la escucha offline una vez finalizado el uso del micrófono o audio.
         */
        fun resumeListening() {
            instance?.let { service ->
                service.mainHandler.post {
                    service.resumeListeningInternal()
                }
            }
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    private var wakeLock: PowerManager.WakeLock? = null

    // Vosk Engine
    private var voskModel: Model? = null
    private var voskRecognizer: Recognizer? = null
    private var voskModelDir: File? = null
    private var isModelLoaded = false
    private var currentlyLoadedType: VoskModelManager.ModelType? = null
    private var isLoadingModel = false

    // AudioRecord Thread Worker
    @Volatile private var audioRecord: AudioRecord? = null
    private val captureLock = Any()
    private var audioRecordJob: Job? = null

    @Volatile private var isDestroyed = false
    @Volatile private var isPaused = false
    private var pauseReason = ""

    // Contador de errores consecutivos para retraso progresivo ante fallos de AudioRecord
    private var consecutiveErrors = 0

    // Vigilante timestamps
    @Volatile private var lastAudioTimestamp = SystemClock.elapsedRealtime()
    private var pausedTimestamp = 0L

    private var lastPartialText = ""
    @Volatile private var commandMode = false
    private var commandRequest: CommandRequest? = null
    @Volatile private var commandGeneration = 0L
    private val commandTimeout = Runnable { finishCommand(null, "Se agotó el tiempo de escucha offline. Repite la orden.") }

    private fun beginCommand(request: CommandRequest) {
        cancelCommand()
        commandRequest = request
        commandMode = true
        commandGeneration++
        isPaused = false
        _listeningState.value = "Preparando comando offline"
        mainHandler.removeCallbacks(commandTimeout)
        mainHandler.postDelayed(commandTimeout, 15000L)
        initOrStartVosk()
    }

    private fun cancelCommand() {
        commandGeneration++
        commandMode = false
        commandRequest = null
        mainHandler.removeCallbacks(commandTimeout)
        if (!isDestroyed) pauseListeningInternal("Fin de captura de comando")
    }

    private fun finishCommand(text: String?, error: String?) {
        val request = commandRequest ?: return
        cancelCommand()
        if (!text.isNullOrBlank()) request.onText(text) else request.onError(error ?: "No se reconoció la orden offline.")
    }


    private val stableHighMarkerRunnable = Runnable {
        if (!isDestroyed && !isPaused && _isServiceRunning.value && isModelLoaded) {
            val marker = File(filesDir, "loading_high.marker")
            if (marker.exists()) {
                try {
                    marker.delete()
                    Log.d(TAG, "loading_high.marker eliminado tras 15s de captura estable.")
                } catch (e: Exception) {
                    Log.w(TAG, "Error eliminando loading_high.marker: ${e.message}")
                }
            }
        }
    }

    private val partialCheckRunnable = Runnable {
        if (!isDestroyed && !isPaused) {
            val current = lastPartialText.trim()
            if (current.isNotBlank()) {
                val match = matchWake(current)
                if (match.matched && match.isJustActivation) {
                    Log.d(TAG, "Activación anticipada por parcial")
                    mainHandler.post {
                        if (isPaused || isDestroyed) return@post
                        pauseListeningInternal("Activación anticipada por parcial")
                        com.example.engine.AdisEngine.getInstance(this@WakeWordForegroundService).handleWakeWordDetected(null, true)
                    }
                }
            }
        }
    }

    private val restartRunnable = Runnable {
        if (!isDestroyed && !isPaused && _isServiceRunning.value) {
            startAudioRecordingLoop()
        }
    }

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (!isDestroyed && _isServiceRunning.value) {
                val now = SystemClock.elapsedRealtime()

                // Vigilante 1: Si está pausado más de 20 segundos por cualquier motivo, reanudar automáticamente
                if (isPaused && pausedTimestamp > 0L && (now - pausedTimestamp > 20_000L) &&
                    !com.example.engine.AdisEngine.getInstance(this@WakeWordForegroundService).hasActiveAudioSession()) {
                    Log.w(TAG, "Vigilante: Servicio pausado por más de 20 segundos ($pauseReason). Reanudando automáticamente.")
                    resumeListeningInternal()
                }

                // Vigilante 2: Si está activo, no pausado y sin paquetes de audio procesados en 45 segundos, reiniciar AudioRecord
                if (!isPaused && isModelLoaded && (now - lastAudioTimestamp > 45_000L)) {
                    Log.w(TAG, "Vigilante: Sin actividad de audio en 45 segundos. Reiniciando AudioRecord.")
                    lastAudioTimestamp = now
                    mainHandler.post {
                        stopAudioRecord()
                        scheduleRestart(400)
                    }
                }

                mainHandler.postDelayed(this, 10_000L) // Chequeo periódico cada 10s
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Log.d(TAG, "iniciando servicio en onCreate()")
        _listeningState.value = "Iniciando servicio..."
        createNotificationChannel()

        // Inicializar WakeLock parcial
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Adis:WakeLock")?.apply {
                setReferenceCounted(false)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error creando WakeLock: ${e.message}", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        if (action == ACTION_STOP) {
            Log.d(TAG, "Deteniendo servicio por ACTION_STOP")
            stopForegroundService()
            return START_NOT_STICKY
        }

        // Llamar a startForeground de inmediato
        try {
            val notification = createNotification("Adis está escuchando (\"Oye Adis\")...")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error en startForeground: ${e.message}", e)
            _lastErrorCode.value = "No se pudo iniciar el servicio de micrófono"
            queuedCommand?.onError?.invoke(_lastErrorCode.value)
            queuedCommand = null
            stopForegroundService()
            return START_NOT_STICKY
        }

        // Una orden START repetida no interrumpe una sesión manual o TTS.
        if (_isServiceRunning.value) return START_STICKY

        renewWakeLock()

        _isServiceRunning.value = true
        isDestroyed = false
        isPaused = false
        consecutiveErrors = 0
        lastAudioTimestamp = SystemClock.elapsedRealtime()
        pausedTimestamp = 0L

        // Iniciar el vigilante periódico una sola vez
        mainHandler.removeCallbacks(watchdogRunnable)
        mainHandler.postDelayed(watchdogRunnable, 10_000L)

        // Cargar modelo Vosk e iniciar escucha offline
        val queued = queuedCommand
        queuedCommand = null
        if (queued != null) beginCommand(queued) else initOrStartVosk()

        return START_STICKY
    }

    private fun renewWakeLock() {
        try {
            if (wakeLock?.isHeld != true) {
                wakeLock?.acquire(10 * 60 * 1000L) // 10 minutos
                Log.d(TAG, "WakeLock renovado")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error adquiriendo/renovando WakeLock: ${e.message}")
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_wake_word_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.channel_wake_word_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun createNotification(subtitle: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, WakeWordForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Adis - Reconocimiento offline activo")
            .setContentText(subtitle)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.action_stop),
                stopPendingIntent
            )
            .build()
    }

    private fun updateNotification(subtitle: String) {
        try {
            val notification = createNotification(subtitle)
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Log.w(TAG, "Error actualizando notificación: ${e.message}")
        }
    }

    private fun checkAndHandleCrashMarker() {
        val marker = File(filesDir, "loading_high.marker")
        if (marker.exists()) {
            Log.w(TAG, "loading_high.marker detectado al iniciar. La carga previa del modelo HIGH cerró la app.")
            try { marker.delete() } catch (_: Exception) {}
            VoskModelManager.setModelIncompatible(this, VoskModelManager.ModelType.HIGH, true)
            if (VoskModelManager.ModelType.SMALL in VoskModelManager.installedTypes.value) {
                VoskModelManager.selectModel(this, VoskModelManager.ModelType.SMALL)
            }
            _lastErrorCode.value = "El modelo de alta precisión no funcionó en este teléfono. Volví al modelo pequeño."
        }
    }

    private fun fallbackFromHigh(reason: String, errorLog: String? = null) {
        _loadedModelLabel.value = "Ninguno"
        mainHandler.removeCallbacks(stableHighMarkerRunnable)
        val marker = File(filesDir, "loading_high.marker")
        if (marker.exists()) {
            try { marker.delete() } catch (_: Exception) {}
        }
        VoskModelManager.setModelIncompatible(this@WakeWordForegroundService, VoskModelManager.ModelType.HIGH, true)

        val smallInstalled = VoskModelManager.ModelType.SMALL in VoskModelManager.installedTypes.value
        if (smallInstalled) {
            VoskModelManager.selectModel(this@WakeWordForegroundService, VoskModelManager.ModelType.SMALL)
            _lastErrorCode.value = reason
            if (errorLog != null) {
                _listeningState.value = errorLog
            }
        } else {
            _lastErrorCode.value = "El modelo de alta precisión no funcionó y no tienes el pequeño. Descárgalo para que Adis te escuche."
            _listeningState.value = "Falta el modelo pequeño"
        }

        stopAudioRecord()
        try {
            voskRecognizer?.close()
        } catch (_: Exception) {}
        voskRecognizer = null

        try {
            voskModel?.close()
        } catch (_: Exception) {}
        voskModel = null
        voskModelDir = null
        isModelLoaded = false
        currentlyLoadedType = null

        if (smallInstalled) {
            mainHandler.postDelayed({
                if (!isDestroyed && _isServiceRunning.value) {
                    initOrStartVosk()
                }
            }, 500L)
        }
    }

    /**
     * Carga el modelo Vosk desde filesDir si no ha sido cargado aún.
     */
    private fun initOrStartVosk() {
        if (isDestroyed) return

        // Regla 2: Actualizar estado antes de decidir targetType
        VoskModelManager.checkModelStatus(applicationContext)

        checkAndHandleCrashMarker()

        // Regla 4: Si el modelo en uso está marcado como incompatible, no lo cargues: usa SMALL si está instalado
        var targetType = VoskModelManager.selectedType.value ?: VoskModelManager.ModelType.SMALL
        val incompatibles = VoskModelManager.incompatibleTypes.value
        if (targetType in incompatibles) {
            if (VoskModelManager.ModelType.SMALL in VoskModelManager.installedTypes.value) {
                targetType = VoskModelManager.ModelType.SMALL
                VoskModelManager.selectModel(this, VoskModelManager.ModelType.SMALL)
            }
        }

        val targetDir = VoskModelManager.getModelDirectory(this@WakeWordForegroundService)
        
        if (voskModel != null && voskRecognizer != null && voskModelDir == targetDir && currentlyLoadedType == targetType) {
            startAudioRecordingLoop()
            return
        }

        // Regla 3: Evitar cargas simultáneas
        if (isLoadingModel) {
            Log.d(TAG, "Carga de modelo ya en curso, ignorando llamada simultánea.")
            return
        }
        
        // Regla 5: Al cambiar de modelo, cierra voskRecognizer y voskModel anteriores antes de cargar el nuevo
        stopAudioRecord()
        _loadedModelLabel.value = "Ninguno"
        mainHandler.removeCallbacks(stableHighMarkerRunnable)
        try {
            voskRecognizer?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error liberando modelo anterior: ${e.message}")
        }
        voskRecognizer = null

        try {
            voskModel?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error liberando modelo anterior: ${e.message}")
        }
        voskModel = null
        voskModelDir = null
        isModelLoaded = false
        currentlyLoadedType = null

        isLoadingModel = true
        serviceScope.launch {
            try {
                _listeningState.value = "Cargando modelo..."
                updateNotification("Cargando modelo Vosk...")

                val modelDir = VoskModelManager.getModelDirectory(this@WakeWordForegroundService)
                if (!VoskModelManager.isModelValid(modelDir)) {
                    Log.w(TAG, "Modelo Vosk no encontrado en ${modelDir.absolutePath}. Esperando descarga.")
                    _listeningState.value = "Esperando descarga del modelo..."
                    _lastErrorCode.value = "Modelo de voz offline no descargado"
                    _loadedModelLabel.value = "Ninguno"
                    return@launch
                }

                // Regla 1: Antes de cargar el modelo cuando es HIGH, crea el archivo marker
                if (targetType == VoskModelManager.ModelType.HIGH) {
                    try {
                        val marker = File(filesDir, "loading_high.marker")
                        if (!marker.exists()) {
                            marker.createNewFile()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "No se pudo crear loading_high.marker: ${e.message}")
                    }
                }

                try {
                    withContext(NonCancellable) {
                        val (model, recognizer) = withContext(Dispatchers.IO) {
                            val model = Model(modelDir.absolutePath)
                            try {
                                model to Recognizer(model, SAMPLE_RATE.toFloat()).apply { setMaxAlternatives(3) }
                            } catch (t: Throwable) {
                                model.close()
                                throw t
                            }
                        }
                        // La carga nativa no es cancelable: publicar o liberar en el hilo principal.
                        if (isDestroyed || !serviceScope.isActive) {
                            recognizer.close()
                            model.close()
                        } else {
                            voskModel = model
                            voskRecognizer = recognizer
                            voskModelDir = modelDir
                            isModelLoaded = true
                            currentlyLoadedType = targetType
                        }
                    }
                    if (isDestroyed) return@launch
                    Log.d(TAG, "Modelo Vosk ($targetType) cargado con éxito.")
                    _loadedModelLabel.value = if (targetType == VoskModelManager.ModelType.HIGH) "Alta precisión" else "Pequeño"
                    consecutiveErrors = 0
                    startAudioRecordingLoop()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // Regla 4: CancellationException no es error ni marca incompatible
                    throw e
                } catch (t: Throwable) {
                    // Regla 2: Captura OutOfMemoryError y cualquier Throwable al cargar el modelo: si falla el HIGH, aplica fallback
                    _loadedModelLabel.value = "Ninguno"
                    Log.e(TAG, "Error cargando modelo Vosk ($targetType): ${t.message}", t)
                    if (targetType == VoskModelManager.ModelType.HIGH) {
                        fallbackFromHigh(
                            reason = "El modelo de alta precisión no funcionó en este teléfono. Volví al modelo pequeño.",
                            errorLog = "Error al cargar modelo Vosk (HIGH): ${t.message}"
                        )
                    } else {
                        _listeningState.value = "Error al cargar modelo Vosk"
                        _lastErrorCode.value = "Error Vosk: ${t.message}"
                    }
                }
            } finally {
                isLoadingModel = false
            }
        }
    }

    /**
     * Inicia el bucle continuo de AudioRecord a 16000 Hz Mono en un hilo de fondo (Dispatchers.IO).
     */
    private fun startAudioRecordingLoop() {
        if (isDestroyed || isPaused) {
            Log.d(TAG, "No se inicia captura de audio: isDestroyed=$isDestroyed, isPaused=$isPaused")
            return
        }

        val recognizer = voskRecognizer
        if (recognizer == null) {
            if (isLoadingModel) {
                Log.d(TAG, "Recognizer es null pero el modelo se está cargando. Esperando.")
                return
            }
            Log.w(TAG, "No hay Recognizer disponible aún.")
            initOrStartVosk()
            return
        }

        renewWakeLock()
        stopAudioRecord()

        mainHandler.removeCallbacks(stableHighMarkerRunnable)
        if (currentlyLoadedType == VoskModelManager.ModelType.HIGH) {
            mainHandler.postDelayed(stableHighMarkerRunnable, 15_000L)
        }

        audioRecordJob = serviceScope.launch(Dispatchers.IO) {
          synchronized(captureLock) {
            if (!isActive || isDestroyed || isPaused) return@synchronized
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            var suppressor: NoiseSuppressor? = null
            var gainControl: AutomaticGainControl? = null
            try {
                recognizer.reset()
                val minBufferSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val bufferSize = maxOf(minBufferSize, SAMPLE_RATE * 2) // ~1 segundo de buffer

                if (ContextCompat.checkSelfPermission(this@WakeWordForegroundService, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    throw SecurityException("Permiso de micrófono no concedido")
                }
                val record = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )

                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    record.release()
                    throw IllegalStateException("AudioRecord no pudo inicializarse con VOICE_RECOGNITION")
                }

                val audioSessionId = record.audioSessionId
                if (NoiseSuppressor.isAvailable()) {
                    try {
                        suppressor = NoiseSuppressor.create(audioSessionId)
                        suppressor?.enabled = true
                    } catch (_: Exception) {}
                }
                if (AutomaticGainControl.isAvailable()) {
                    try {
                        gainControl = AutomaticGainControl.create(audioSessionId)
                        gainControl?.enabled = true
                    } catch (_: Exception) {}
                }

                audioRecord = record
                record.startRecording()
                isCapturingAudio.value = true

                mainHandler.post {
                    if (isPaused || isDestroyed) return@post
                    _lastErrorCode.value = "Ninguno"
                    _listeningState.value = if (commandMode) "Escuchando comando offline" else "Escuchando activación offline"
                    if (commandMode) {
                        commandRequest?.onReady?.invoke()
                        mainHandler.removeCallbacks(commandTimeout)
                        mainHandler.postDelayed(commandTimeout, 8000L)
                    }
                    updateNotification("Escuchando \"Oye Adis\" offline...")
                    lastAudioTimestamp = SystemClock.elapsedRealtime()
                    consecutiveErrors = 0
                }

                Log.d(TAG, "Captura continua de audio iniciada a 16000 Hz Mono")

                val buffer = ByteArray(4096)
                var lastPartialTime = 0L

                var perfWindowStartTime = SystemClock.elapsedRealtime()
                var perfTotalProcessNs = 0L
                var perfTotalAudioSamples = 0L
                var slowStreakStartMs = 0L

                while (isActive && !isPaused && !isDestroyed) {
                    val bytesRead = record.read(buffer, 0, buffer.size)
                    if (bytesRead > 0) {
                        lastAudioTimestamp = SystemClock.elapsedRealtime()

                        // Calcular RMS del buffer
                        var sumSquares = 0.0
                        val sampleCount = bytesRead / 2
                        val pcmShorts = ShortArray(sampleCount)
                        for (i in 0 until sampleCount) {
                            val low = buffer[i * 2].toInt() and 0xFF
                            val high = buffer[i * 2 + 1].toInt()
                            val sample = (high shl 8) or low
                            pcmShorts[i] = sample.toShort()
                            sumSquares += sample.toDouble() * sample.toDouble()
                        }
                        val rms = if (sampleCount > 0) sqrt(sumSquares / sampleCount) else 0.0
                        val normRms = (rms / 32768.0).toFloat().coerceIn(0f, 1f)
                        _audioLevel.value = normRms

                        // Si el nivel RMS es bajo, aplicar ganancia digital suave (con tope para no saturar)
                        val processedBuffer = if (rms < 1500.0 && rms > 10.0) {
                            val gain = (3000.0 / (rms + 1.0)).coerceIn(1.0, 3.0)
                            val modifiedBytes = ByteArray(bytesRead)
                            for (i in 0 until sampleCount) {
                                var amplified = (pcmShorts[i] * gain).toInt()
                                if (amplified > 32767) amplified = 32767
                                if (amplified < -32768) amplified = -32768
                                modifiedBytes[i * 2] = (amplified and 0xFF).toByte()
                                modifiedBytes[i * 2 + 1] = ((amplified shr 8) and 0xFF).toByte()
                            }
                            modifiedBytes
                        } else {
                            buffer
                        }

                        // Pasar los bytes a Vosk midiendo tiempo total para HIGH (acceptWaveForm, partialResult y result juntos)
                        val t0 = System.nanoTime()
                        val isFinalSilence = recognizer.acceptWaveForm(processedBuffer, bytesRead)
                        if (isFinalSilence) {
                            val jsonResult = recognizer.result
                            handleVoskResultJson(jsonResult)
                        } else {
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastPartialTime > 250L) {
                                lastPartialTime = now
                                val jsonPartial = recognizer.partialResult
                                handleVoskPartialJson(jsonPartial)
                            }
                        }
                        val elapsedNs = System.nanoTime() - t0

                        // Regla 7: Si con HIGH el promedio supera el 70% de duración de audio durante 8s seguidos -> fallback
                        if (currentlyLoadedType == VoskModelManager.ModelType.HIGH) {
                            perfTotalProcessNs += elapsedNs
                            perfTotalAudioSamples += sampleCount

                            val now = SystemClock.elapsedRealtime()
                            if (now - perfWindowStartTime >= 1000L) {
                                val windowAudioNs = (perfTotalAudioSamples.toDouble() / SAMPLE_RATE * 1_000_000_000.0).toLong()
                                if (windowAudioNs > 0) {
                                    val ratio = perfTotalProcessNs.toDouble() / windowAudioNs.toDouble()
                                    if (ratio > 0.70) {
                                        if (slowStreakStartMs == 0L) {
                                            slowStreakStartMs = perfWindowStartTime
                                        }
                                        if (now - slowStreakStartMs >= 8_000L) {
                                            Log.w(TAG, "Modelo HIGH excedió el 70% de duración de audio durante 8s seguidos (ratio=$ratio)")
                                            mainHandler.post {
                                                fallbackFromHigh(
                                                    reason = "El modelo de alta precisión es demasiado lento para este teléfono.",
                                                    errorLog = "Modelo HIGH demasiado lento"
                                                )
                                            }
                                            break
                                        }
                                    } else {
                                        slowStreakStartMs = 0L
                                    }
                                }
                                perfWindowStartTime = now
                                perfTotalProcessNs = 0L
                                perfTotalAudioSamples = 0L
                            }
                        }
                    } else if (bytesRead < 0) {
                        throw IllegalStateException("AudioRecord devolvió $bytesRead")
                    }
                }
            } catch (e: SecurityException) {
                mainHandler.post {
                    _lastErrorCode.value = "Permiso de micrófono no concedido. Abre ADIS y revisa sus permisos."
                    stopForegroundService()
                }
            } catch (e: Exception) {
                if (isActive && !isPaused && !isDestroyed) mainHandler.post {
                    consecutiveErrors++
                    val delay = calculateBackoffDelay()
                    _lastErrorCode.value = "AudioRecord error: ${e.message}"
                    _listeningState.value = "Error de micrófono, reintentando..."
                    scheduleRestart(delay)
                }
            } finally {
                isCapturingAudio.value = false
                try { suppressor?.release() } catch (_: Exception) { }
                try { gainControl?.release() } catch (_: Exception) { }
                try { audioRecord?.stop() } catch (_: Exception) { }
                try { audioRecord?.release() } catch (_: Exception) { }
                audioRecord = null
            }
          }
        }
    }

    private fun getSensitivity(): WakeWordMatcher.Sensitivity {
        val prefs = getSharedPreferences("adis_voice_prefs", Context.MODE_PRIVATE)
        val s = prefs.getString("sensitivity", "NORMAL") ?: "NORMAL"
        return try { WakeWordMatcher.Sensitivity.valueOf(s) } catch (e: Exception) { WakeWordMatcher.Sensitivity.NORMAL }
    }

    private fun matchWake(text: String): WakeWordMatchResult {
        val regular = WakeWordMatcher.match(text, getSensitivity())
        return if (regular.matched) regular else WakeCalibration.match(this, text) ?: regular
    }

    private fun handleVoskPartialJson(jsonStr: String) {
        if (commandMode) return
        try {
            val obj = JSONObject(jsonStr)
            val partial = obj.optString("partial", "").trim()
            if (partial.isNotBlank()) {
                mainHandler.post {
                    val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    _lastHeardText.value = "Audio procesado localmente"
                }
                val match = matchWake(partial)
                if (match.matched) {
                    mainHandler.post {
                        _listeningState.value = "Escuchando comando..."
                    }
                    if (partial != lastPartialText) {
                        lastPartialText = partial
                        mainHandler.removeCallbacks(partialCheckRunnable)
                        mainHandler.postDelayed(partialCheckRunnable, 700L)
                    }
                } else {
                    lastPartialText = ""
                    mainHandler.removeCallbacks(partialCheckRunnable)
                }
            }
        } catch (_: Exception) {}
    }

    private fun handleVoskResultJson(jsonStr: String) {
        mainHandler.removeCallbacks(partialCheckRunnable)
        lastPartialText = ""
        try {
            val obj = JSONObject(jsonStr)
            val alternatives = obj.optJSONArray("alternatives")
            val candidateTexts = mutableListOf<String>()
            if (alternatives != null) {
                for (i in 0 until alternatives.length()) {
                    val alt = alternatives.optJSONObject(i)
                    val t = alt?.optString("text", "")?.trim() ?: ""
                    if (t.isNotBlank()) candidateTexts.add(t)
                }
            }
            val mainText = obj.optString("text", "").trim()
            if (mainText.isNotBlank() && !candidateTexts.contains(mainText)) {
                candidateTexts.add(mainText)
            }

            if (commandMode) {
                val generation = commandGeneration
                val text = mainText.ifBlank { candidateTexts.firstOrNull().orEmpty() }
                if (text.isNotBlank()) mainHandler.post {
                    if (commandMode && generation == commandGeneration && !isDestroyed) finishCommand(text, null)
                }
                return
            }

            var matchedResult: WakeWordMatchResult? = null
            var bestText = ""
            for (text in candidateTexts) {
                val match = matchWake(text)
                if (match.matched) {
                    matchedResult = match
                    bestText = text
                    break
                }
            }

            if (matchedResult == null && candidateTexts.isNotEmpty()) {
                bestText = mainText.ifBlank { candidateTexts.first() }
                matchedResult = matchWake(bestText)
            }

            if (bestText.isNotBlank()) {
                mainHandler.post {
                    val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    _lastHeardText.value = if (matchedResult?.matched == true) "Activación reconocida offline" else "Audio sin activación"
                    consecutiveErrors = 0
                    
                    val activated = matchedResult?.matched == true
                    val entry = HeardEntry(if (activated) matchedResult?.matchedPhrase.orEmpty() else "Audio sin activación", System.currentTimeMillis(), activated, if (activated) "Activado" else "No coincide")
                    recentHeardEntries.value = (listOf(entry) + recentHeardEntries.value).take(20)
                    
                    if (activated) {
                        lastWakeDetectionTime.value = System.currentTimeMillis()
                        lastWakeDetectionPhrase.value = matchedResult?.matchedPhrase.orEmpty()
                        wakeDetectionCount.value = wakeDetectionCount.value + 1
                    }
                }

                Log.d(TAG, "Resultado final de Vosk procesado")

                if (matchedResult?.matched == true) {
                    Log.d(TAG, "Palabra de activación detectada")

                    mainHandler.post {
                        if (isPaused || isDestroyed) return@post
                        pauseListeningInternal("Procesando 'Oye Adis'")
                        com.example.engine.AdisEngine.getInstance(this@WakeWordForegroundService).handleWakeWordDetected(
                            matchedResult.remainingCommand,
                            matchedResult.isJustActivation
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error parseando resultado de Vosk: ${e.message}")
        }
    }

    /**
     * Calcula el retraso progresivo ante errores seguidos de AudioRecord:
     * 400 ms -> 800 ms -> 1500 ms -> máx 3000 ms.
     */
    private fun calculateBackoffDelay(): Long {
        return when (consecutiveErrors) {
            0 -> 400L
            1 -> 800L
            2 -> 1500L
            else -> 3000L
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (isDestroyed || isPaused) return

        Log.d(TAG, "Programando reinicio de captura en $delayMs ms (errores seguidos: $consecutiveErrors)")
        _listeningState.value = "Reiniciando captura ($delayMs ms)..."

        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    /**
     * Detiene y libera la captura de AudioRecord.
     */
    private fun stopAudioRecord() {
        mainHandler.removeCallbacks(stableHighMarkerRunnable)
        isCapturingAudio.value = false
        audioRecordJob?.cancel()
        audioRecordJob = null
        // stop() desbloquea read(); el worker libera el recurso antes del relevo.
        try { audioRecord?.stop() } catch (_: Exception) { }
        synchronized(captureLock) { }
        lastPartialText = ""
        mainHandler.removeCallbacks(partialCheckRunnable)
    }

    fun pauseListeningInternal(reason: String) {
        Log.d(TAG, "Pausando captura de audio: $reason")
        isPaused = true
        pauseReason = reason
        pausedTimestamp = SystemClock.elapsedRealtime()
        _listeningState.value = "Pausado"

        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(partialCheckRunnable)
        stopAudioRecord()
    }

    fun resumeListeningInternal() {
        if (isDestroyed || !_isServiceRunning.value) return
        if (!isPaused) return
        Log.d(TAG, "Reanudando captura continua tras pausa ($pauseReason)")
        isPaused = false
        pauseReason = ""
        pausedTimestamp = 0L
        consecutiveErrors = 0
        scheduleRestart(300)
    }

    private fun stopForegroundService() {
        Log.d(TAG, "Deteniendo servicio y liberando recursos")
        finishCommand(null, "El servicio offline se detuvo. Abre ADIS y reinícialo desde el diagnóstico.")
        isDestroyed = true
        _isServiceRunning.value = false
        _listeningState.value = "Detenido"
        _loadedModelLabel.value = "Ninguno"

        val marker = File(filesDir, "loading_high.marker")
        if (marker.exists()) {
            try { marker.delete() } catch (_: Exception) {}
        }

        mainHandler.removeCallbacks(stableHighMarkerRunnable)
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(watchdogRunnable)
        mainHandler.removeCallbacks(partialCheckRunnable)
        stopAudioRecord()

        try {
            voskRecognizer?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error cerrando Recognizer: ${e.message}")
        }
        voskRecognizer = null

        try {
            voskModel?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error cerrando Model: ${e.message}")
        }
        voskModel = null
        isModelLoaded = false

        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error liberando WakeLock: ${e.message}")
        }

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "onDestroy() - Liberando todos los recursos de Vosk y AudioRecord")
        finishCommand(null, "Android detuvo el servicio offline. Abre ADIS para reiniciarlo.")
        instance = null
        isDestroyed = true
        _isServiceRunning.value = false
        _listeningState.value = "Detenido"
        _loadedModelLabel.value = "Ninguno"

        val marker = File(filesDir, "loading_high.marker")
        if (marker.exists()) {
            try { marker.delete() } catch (_: Exception) {}
        }

        mainHandler.removeCallbacks(stableHighMarkerRunnable)
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(watchdogRunnable)
        mainHandler.removeCallbacks(partialCheckRunnable)
        stopAudioRecord()

        try {
            voskRecognizer?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error cerrando Recognizer en onDestroy: ${e.message}")
        }
        voskRecognizer = null

        try {
            voskModel?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error cerrando Model en onDestroy: ${e.message}")
        }
        voskModel = null
        isModelLoaded = false

        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error liberando WakeLock en onDestroy: ${e.message}")
        }
        wakeLock = null

        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

