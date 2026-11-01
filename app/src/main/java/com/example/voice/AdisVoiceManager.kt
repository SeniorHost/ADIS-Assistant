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
    private var activeUtteranceId: String? = null
    private var recognitionActive = false
    private var recognitionGeneration = 0L
    private val speechPulseEnd = Runnable { _audioAmplitude.value = 0f }
    private val speechTimeoutRunnable = Runnable { finishSpeech(activeUtteranceId) }

    private fun finishSpeech(id: String?) {
        if (id == null || id != activeUtteranceId) return
        activeUtteranceId = null
        mainHandler.removeCallbacks(speechTimeoutRunnable)
        try { textToSpeech?.stop() } catch (_: Exception) { }
        _isSpeaking.value = false
        _audioAmplitude.value = 0f
        mainHandler.removeCallbacks(speechPulseEnd)
        val callback = pendingSpeechCompletionCallback
        pendingSpeechCompletionCallback = null
        if (callback != null) callback() else WakeWordForegroundService.resumeListening()
    }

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
                            if (utteranceId != activeUtteranceId) return@post
                            _isSpeaking.value = true
                            WakeWordForegroundService.pauseListening("Adis hablando")
                        }
                    }

                    // Timing supplied by the TTS engine at playback, not a fabricated audio waveform.
                    override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                        mainHandler.post {
                            if (utteranceId != activeUtteranceId || !_isSpeaking.value) return@post
                            _audioAmplitude.value = 0.8f
                            mainHandler.removeCallbacks(speechPulseEnd)
                            mainHandler.postDelayed(speechPulseEnd, 120L)
                        }
                    }
                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            finishSpeech(utteranceId)
                        }
                    }

                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            finishSpeech(utteranceId)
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
            activeUtteranceId = utteranceId
            mainHandler.removeCallbacks(speechTimeoutRunnable)
            mainHandler.postDelayed(speechTimeoutRunnable, (text.length * 120L).coerceIn(10000L, 120000L))
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }

            if (isTtsReady && textToSpeech != null) {
                try {
                    val result = textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
                    if (result == TextToSpeech.ERROR) finishSpeech(utteranceId)
                } catch (_: Exception) { finishSpeech(utteranceId) }
            } else {
                finishSpeech(utteranceId)
            }
        }
    }

    /**
     * Detiene el habla en silencio sin invocar callback ni llamar a resumeListening().
     * Usado internamente por startListening().
     */
    fun stopSpeakingSilently() {
        mainHandler.removeCallbacks(speechPulseEnd)
        _audioAmplitude.value = 0f
        activeUtteranceId = null
        mainHandler.removeCallbacks(speechTimeoutRunnable)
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
        activeUtteranceId = null
        mainHandler.removeCallbacks(speechTimeoutRunnable)
        val callback = pendingSpeechCompletionCallback
        pendingSpeechCompletionCallback = null

        try {
            textToSpeech?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error deteniendo TTS: ${e.message}")
        }
        _isSpeaking.value = false
        if (callback != null) callback() else WakeWordForegroundService.resumeListening()
    }

    /**
     * Inicia el micrófono manual de pantalla siempre en el hilo principal.
     */
    fun startListening() {
        mainHandler.post {
            if (recognitionActive) return@post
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
                    val generation = ++recognitionGeneration
                    fun current() = generation == recognitionGeneration
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(p: Bundle?) { if (current()) this@AdisVoiceManager.onReadyForSpeech(p) }
                        override fun onBeginningOfSpeech() { if (current()) this@AdisVoiceManager.onBeginningOfSpeech() }
                        override fun onRmsChanged(v: Float) { if (current()) this@AdisVoiceManager.onRmsChanged(v) }
                        override fun onBufferReceived(b: ByteArray?) { if (current()) this@AdisVoiceManager.onBufferReceived(b) }
                        override fun onEndOfSpeech() { if (current()) this@AdisVoiceManager.onEndOfSpeech() }
                        override fun onError(e: Int) { if (current()) this@AdisVoiceManager.onError(e) }
                        override fun onResults(b: Bundle?) { if (current()) this@AdisVoiceManager.onResults(b) }
                        override fun onPartialResults(b: Bundle?) { if (current()) this@AdisVoiceManager.onPartialResults(b) }
                        override fun onEvent(t: Int, b: Bundle?) { if (current()) this@AdisVoiceManager.onEvent(t, b) }
                    })
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CL")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-CL")
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, "es-CL")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }

                recognitionActive = true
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
                recognitionActive = false
                destroyRecognizer()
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
        recognitionGeneration++
        recognitionActive = false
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
    }

    override fun onRmsChanged(rmsdB: Float) {
        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        _audioAmplitude.value = normalized

    }

    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        // Mantener sesión y plazo hasta onResults/onError.
        _isListening.value = true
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
