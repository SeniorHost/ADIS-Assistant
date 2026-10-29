package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.service.WakeWordForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

class AdisVoiceManager(
    private val context: Context
) : RecognitionListener {

    companion object {
        private const val TAG = "AdisVoiceManager"
        private const val MANUAL_LISTENING_TIMEOUT_MS = 8000L
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var isTtsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _audioAmplitude = MutableStateFlow(0f)
    val audioAmplitude: StateFlow<Float> = _audioAmplitude.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    var onSpeechRecognized: ((String) -> Unit)? = null
    var onSpeechError: ((String) -> Unit)? = null
    var onSpeechEnd: (() -> Unit)? = null

    private var pendingSpeechCompletionCallback: (() -> Unit)? = null

    // Cancelar la escucha manual si no hay voz en 8 segundos
    private val silenceTimeoutRunnable = Runnable {
        if (_isListening.value) {
            Log.w(TAG, "Escucha manual cancelada por inactividad (sin voz en 8s)")
            stopListening()
            onSpeechError?.invoke("No se detectó voz en 8 segundos.")
        }
    }

    init {
        initTts()
    }

    private fun initTts() {
        textToSpeech = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val chileLocale = Locale.forLanguageTag("es-CL")
                val result = textToSpeech?.setLanguage(chileLocale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    textToSpeech?.setLanguage(Locale.forLanguageTag("es"))
                }
                textToSpeech?.setSpeechRate(1.0f)
                textToSpeech?.setPitch(1.05f)

                textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post {
                            _isSpeaking.value = true
                            WakeWordForegroundService.pauseListening("Adis hablando")
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            _isSpeaking.value = false
                            val callback = pendingSpeechCompletionCallback
                            pendingSpeechCompletionCallback = null

                            if (callback != null) {
                                // NO llamar a resumeListening() cuando speak tenga callback de seguimiento
                                callback.invoke()
                            } else {
                                // Solo reanudar si no hay acción posterior
                                WakeWordForegroundService.resumeListening()
                            }
                        }
                    }

                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            _isSpeaking.value = false
                            val callback = pendingSpeechCompletionCallback
                            pendingSpeechCompletionCallback = null

                            if (callback != null) {
                                callback.invoke()
                            } else {
                                WakeWordForegroundService.resumeListening()
                            }
                        }
                    }
                })
                isTtsReady = true
                Log.d(TAG, "TextToSpeech inicializado correctamente en español")
            } else {
                Log.e(TAG, "Error inicializando TextToSpeech: status=$status")
            }
        }
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (text.isBlank()) {
            val callback = onDone
            if (callback != null) {
                callback.invoke()
            } else {
                WakeWordForegroundService.resumeListening()
            }
            return
        }

        mainHandler.post {
            stopListeningInternal(resumeForegroundService = false)
            WakeWordForegroundService.pauseListening("Adis hablando")

            pendingSpeechCompletionCallback = onDone
            _isSpeaking.value = true

            val utteranceId = UUID.randomUUID().toString()
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }

            if (isTtsReady && textToSpeech != null) {
                textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            } else {
                textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                _isSpeaking.value = false
                val cb = pendingSpeechCompletionCallback
                pendingSpeechCompletionCallback = null
                if (cb != null) {
                    cb.invoke()
                } else {
                    WakeWordForegroundService.resumeListening()
                }
            }
        }
    }

    /**
     * Detiene el habla en silencio sin invocar callback ni llamar a resumeListening().
     * Usado internamente por startListening().
     */
    fun stopSpeakingSilently() {
        pendingSpeechCompletionCallback = null
        try {
            textToSpeech?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error deteniendo TTS silenciosamente: ${e.message}")
        }
        _isSpeaking.value = false
    }

    /**
     * Detiene el habla cuando el usuario toca manualmente el orbe.
     */
    fun stopSpeaking() {
        val callback = pendingSpeechCompletionCallback
        pendingSpeechCompletionCallback = null

        try {
            textToSpeech?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error deteniendo TTS: ${e.message}")
        }
        _isSpeaking.value = false
        WakeWordForegroundService.resumeListening()
        callback?.invoke()
    }

    /**
     * Inicia el micrófono manual de pantalla siempre en el hilo principal.
     */
    fun startListening() {
        mainHandler.post {
            // Detener habla silenciosamente sin disparar callbacks
            stopSpeakingSilently()

            // Asegurar que el servicio no use el micrófono
            WakeWordForegroundService.pauseListening("Micrófono manual activo")

            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onSpeechError?.invoke("El reconocimiento de voz no está disponible en este dispositivo.")
                WakeWordForegroundService.resumeListening()
                return@post
            }

            destroyRecognizer()

            try {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(this@AdisVoiceManager)
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CL")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-CL")
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, "es-CL")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }

                speechRecognizer?.startListening(intent)
                _isListening.value = true
                _partialTranscript.value = ""
                _audioAmplitude.value = 0f
                Log.d(TAG, "Iniciado reconocimiento de voz manual (es-CL)")

                // Iniciar timeout de silencio de 8 segundos
                mainHandler.removeCallbacks(silenceTimeoutRunnable)
                mainHandler.postDelayed(silenceTimeoutRunnable, MANUAL_LISTENING_TIMEOUT_MS)
            } catch (e: Exception) {
                Log.e(TAG, "Error iniciando speechRecognizer: ${e.message}", e)
                _isListening.value = false
                WakeWordForegroundService.resumeListening()
                onSpeechError?.invoke("No se pudo iniciar el micrófono: ${e.message}")
            }
        }
    }

    fun stopListening() {
        stopListeningInternal(resumeForegroundService = true)
    }

    private fun stopListeningInternal(resumeForegroundService: Boolean) {
        mainHandler.removeCallbacks(silenceTimeoutRunnable)
        try {
            speechRecognizer?.stopListening()
        } catch (e: Exception) {
            Log.w(TAG, "Error deteniendo speechRecognizer: ${e.message}")
        }
        _isListening.value = false
        _audioAmplitude.value = 0f
        destroyRecognizer()
        if (resumeForegroundService) {
            WakeWordForegroundService.resumeListening()
        }
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.setRecognitionListener(null)
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "Error destruyendo speechRecognizer: ${e.message}")
        }
        speechRecognizer = null
    }

    // --- RecognitionListener Callbacks ---

    override fun onReadyForSpeech(params: Bundle?) {
        _isListening.value = true
    }

    override fun onBeginningOfSpeech() {
        _isListening.value = true
        // Se detectó voz: reiniciar o cancelar timeout de silencio
        mainHandler.removeCallbacks(silenceTimeoutRunnable)
    }

    override fun onRmsChanged(rmsdB: Float) {
        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        _audioAmplitude.value = normalized
        if (normalized > 0.15f) {
            mainHandler.removeCallbacks(silenceTimeoutRunnable)
        }
    }

    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        mainHandler.removeCallbacks(silenceTimeoutRunnable)
        _isListening.value = false
        _audioAmplitude.value = 0f
        onSpeechEnd?.invoke()
    }

    override fun onError(error: Int) {
        mainHandler.removeCallbacks(silenceTimeoutRunnable)
        _isListening.value = false
        _audioAmplitude.value = 0f
        destroyRecognizer()
        WakeWordForegroundService.resumeListening()

        val errorMessage = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH -> "No se reconoció ninguna frase."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Tiempo de escucha agotado."
            SpeechRecognizer.ERROR_AUDIO -> "Error de captura de audio."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permiso de micrófono no concedido."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Error de conexión de red para reconocimiento."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Reconocedor ocupado."
            else -> "Error en el reconocimiento de voz ($error)"
        }
        Log.w(TAG, "SpeechRecognizer error: $errorMessage")
        onSpeechError?.invoke(errorMessage)
    }

    override fun onResults(results: Bundle?) {
        mainHandler.removeCallbacks(silenceTimeoutRunnable)
        _isListening.value = false
        _audioAmplitude.value = 0f
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val recognizedText = matches?.firstOrNull()?.trim() ?: ""
        destroyRecognizer()

        if (recognizedText.isNotEmpty()) {
            _partialTranscript.value = recognizedText
            WakeWordForegroundService.pauseListening("Procesando consulta de voz")
            onSpeechRecognized?.invoke(recognizedText)
        } else {
            WakeWordForegroundService.resumeListening()
        }
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val partial = matches?.firstOrNull()?.trim() ?: ""
        if (partial.isNotEmpty()) {
            _partialTranscript.value = partial
            mainHandler.removeCallbacks(silenceTimeoutRunnable)
        }
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    fun destroy() {
        mainHandler.removeCallbacks(silenceTimeoutRunnable)
        stopSpeakingSilently()
        textToSpeech?.shutdown()
        textToSpeech = null
        destroyRecognizer()
    }
}
