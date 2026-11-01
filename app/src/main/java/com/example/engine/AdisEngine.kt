package com.example.engine

import android.app.Application
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import com.example.MainActivity
import com.example.actions.PhoneCallController
import com.example.actions.PhoneCallResult
import com.example.actions.WhatsAppActionResult
import com.example.actions.WhatsAppController
import com.example.data.api.GeminiManager
import com.example.data.local.AdisDatabase
import com.example.data.model.ActionLog
import com.example.data.model.ActionType
import com.example.data.model.AdisIntentResult
import com.example.data.model.AssistantState
import com.example.data.model.ChatMessage
import com.example.data.model.IntentType
import com.example.data.model.UserSettings
import com.example.service.AdisAccessibilityService
import com.example.service.AdisNotificationListenerService
import com.example.service.WakeWordForegroundService
import com.example.ui.PendingMessageConfirmation
import com.example.ui.PendingMultipleContactsAction
import com.example.util.WakeWordMatcher
import com.example.util.WhatsAppAudioHelper
import com.example.voice.AdisVoiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AdisEngine private constructor(private val context: Application) {

    private val application = context
    private val db = AdisDatabase.getInstance(application)
    private val chatDao = db.chatDao()
    private val actionLogDao = db.actionLogDao()
    private val notificationDao = db.notificationDao()
    private val settingsDao = db.settingsDao()
    private val contactAliasDao = db.contactAliasDao()

    val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val voiceManager = AdisVoiceManager(application)
    val whatsAppController = WhatsAppController(application)

    private val _settings = MutableStateFlow(UserSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private val geminiManager = GeminiManager(
        getCustomApiKey = { _settings.value.customApiKey },
        cooldown = com.example.data.api.GeminiQuota.cooldown,
        isConnected = {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        }
    )

    val visualError = MutableStateFlow(false)

    private val _assistantState = MutableStateFlow(AssistantState.IDLE)
    val assistantState: StateFlow<AssistantState> = _assistantState.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingMessageConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingMessageConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _pendingMultipleContactsAction = MutableStateFlow<PendingMultipleContactsAction?>(null)
    val pendingMultipleContactsAction: StateFlow<PendingMultipleContactsAction?> = _pendingMultipleContactsAction.asStateFlow()

    private var pendingMoreContactsQueue: List<String> = emptyList()
    private var pendingTranscribeText: String? = null
    private var pendingPlayAudioAfterFailContact: String? = null

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    private val _requestContactsPermissionEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val requestContactsPermissionEvent: SharedFlow<Unit> = _requestContactsPermissionEvent.asSharedFlow()

    val audioLevel: StateFlow<Float> = WakeWordForegroundService.audioLevel

    private var wakeWordTimeoutJob: Job? = null
    private val localRouter = LocalIntentRouter(application)
    private var awaitingWakeCommand = false

    init {
        loadSettings()
        setupVoiceCallbacks()
        setupAccessibilityCallbacks()
    }

    private fun setupAccessibilityCallbacks() {
        AdisAccessibilityService.onCallAutoFailed = { msg ->
            engineScope.launch {
                speak("No pude llamar. $msg")
            }
        }
        AdisAccessibilityService.onCallAutoStarted = { name ->
            Log.d("AdisEngine", "Llamada de WhatsApp iniciada")
        }
        AdisAccessibilityService.onAudioPlayStarted = {
            WakeWordForegroundService.pauseListening("Reproduciendo audio")
            _assistantState.value = AssistantState.SPEAKING
        }
        AdisAccessibilityService.onAudioPlayFinished = {
            WakeWordForegroundService.resumeListening()
            _assistantState.value = AssistantState.IDLE
        }
        AdisAccessibilityService.onAudioPlayFailed = { _ ->
            WakeWordForegroundService.resumeListening()
            _assistantState.value = AssistantState.IDLE
            engineScope.launch {
                speak("No pude reproducirlo")
            }
        }
    }

    private fun loadSettings() {
        engineScope.launch(Dispatchers.IO) {
            val current = settingsDao.getSettings() ?: UserSettings()
            _settings.value = current
        }
    }

    fun updateConfirmBeforeSending(enabled: Boolean) {
        engineScope.launch(Dispatchers.IO) {
            val current = settingsDao.getSettings() ?: UserSettings()
            val updated = current.copy(confirmBeforeSending = enabled)
            settingsDao.saveSettings(updated)
            _settings.value = updated
        }
    }

    fun updateCustomApiKey(key: String) {
        engineScope.launch(Dispatchers.IO) {
            val current = settingsDao.getSettings() ?: UserSettings()
            val updated = current.copy(customApiKey = key)
            settingsDao.saveSettings(updated)
            _settings.value = updated
        }
    }

    fun updateWakeWordEnabled(enabled: Boolean) {
        engineScope.launch(Dispatchers.IO) {
            val current = settingsDao.getSettings() ?: UserSettings()
            val updated = current.copy(wakeWordEnabled = enabled)
            settingsDao.saveSettings(updated)
            _settings.value = updated
        }
    }

    fun confirmPendingMessage() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        executeSendMessage(pending.contact, pending.message)
    }

    fun cancelPendingMessage() {
        _pendingConfirmation.value = null
        engineScope.launch {
            val msg = "Envío cancelado."
            chatDao.insert(ChatMessage(sender = "adis", text = msg))
            speak(msg)
        }
    }

    fun clearChatHistory() {
        engineScope.launch(Dispatchers.IO) {
            chatDao.clearAll()
        }
    }

    fun clearActionLogs() {
        engineScope.launch(Dispatchers.IO) {
            actionLogDao.clearAll()
        }
    }

    private fun setupVoiceCallbacks() {
        voiceManager.onSpeechRecognized = { recognizedText ->
            wakeWordTimeoutJob?.cancel()
            awaitingWakeCommand = false
            Log.d("AdisEngine", "Comando de voz recibido")
            if (_assistantState.value == AssistantState.LISTENING || _assistantState.value == AssistantState.THINKING) {
                processUserQuery(recognizedText)
            }
        }

        voiceManager.onSpeechError = { errorMsg ->
            visualError.value = true
            wakeWordTimeoutJob?.cancel()
            awaitingWakeCommand = false
            Log.w("AdisEngine", "Error de voz: $errorMsg")
            _assistantState.value = AssistantState.IDLE
            _statusBannerMessage.value = errorMsg
            WakeWordForegroundService.resumeListening()
        }

        voiceManager.onSpeechEnd = {
            // Android aún procesa la última frase: no cancelar el plazo ni cambiar
            // el estado hasta recibir onResults() o onError().
        }


    }

    private var interactionEpoch = 0L

    fun hasActiveAudioSession(): Boolean =
        voiceManager.isListening.value || voiceManager.isSpeaking.value ||
            _assistantState.value == AssistantState.LISTENING || _assistantState.value == AssistantState.SPEAKING

    fun isSpeakingOrRecent(): Boolean {
        return _assistantState.value == AssistantState.SPEAKING || _assistantState.value == AssistantState.THINKING
    }

    fun toggleListening() {
        if (_assistantState.value == AssistantState.LISTENING) {
            awaitingWakeCommand = false
            wakeWordTimeoutJob?.cancel()
            voiceManager.stopListening()
            _assistantState.value = AssistantState.IDLE
        } else if (_assistantState.value == AssistantState.SPEAKING) {
            voiceManager.stopSpeaking()
            _assistantState.value = AssistantState.IDLE
        } else {
            startListening()
        }
    }

    fun startListening() {
        interactionEpoch++ // Manual listening also supersedes an older external answer.
        visualError.value = false
        _assistantState.value = AssistantState.LISTENING
        _statusBannerMessage.value = null
        voiceManager.startListening()
    }

    fun testWakeWord() {
        com.example.ui.overlay.OrbOverlayManager.onWakeDetected(application)
        WakeWordForegroundService.pauseListening("Prueba manual iniciada")
        handleWakeWordOnly()
    }

    fun onContinuousWakeConfirmed() {
        interactionEpoch++
        visualError.value = false
        _assistantState.value = AssistantState.LISTENING
        _statusBannerMessage.value = "Escuchando frase continua offline"
        com.example.ui.overlay.OrbOverlayManager.onWakeDetected(application)
    }

    fun handleContinuousWakeCompleted(command: String?, isolated: Boolean) {
        if (isolated || command.isNullOrBlank()) handleWakeWordOnly() else processUserQuery(command)
    }

    fun onContinuousCaptureError(message: String) {
        visualError.value = true
        _statusBannerMessage.value = message
        _assistantState.value = AssistantState.IDLE
        WakeWordForegroundService.resumeListening()
    }

    fun handleWakeWordDetected(command: String?, justActivation: Boolean) {
        com.example.ui.overlay.OrbOverlayManager.onWakeDetected(application)
        engineScope.launch {
            if (hasActiveAudioSession()) return@launch
            if (justActivation || command.isNullOrBlank()) {
                handleWakeWordOnly()
            } else {
                awaitingWakeCommand = false
                processUserQuery(command)
            }
        }
    }

    private fun handleWakeWordOnly() {
        interactionEpoch++
        wakeWordTimeoutJob?.cancel()
        awaitingWakeCommand = true
        _assistantState.value = AssistantState.SPEAKING
        speak("Dime") {
            startListening()

        }
    }

    private val localBoundary = com.example.local.LocalQueryBoundary(
        com.example.local.LocalCommandCoordinator(com.example.local.AndroidLocalActions(application))
    )

    fun processUserQuery(query: String) {
        if (query.isBlank()) return
        val epoch = ++interactionEpoch
        visualError.value = false
        engineScope.launch {
            _assistantState.value = AssistantState.THINKING
            localBoundary.dispatch(query, onLocal = localResult@{ outcome ->
                if (epoch != interactionEpoch) return@localResult
                wakeWordTimeoutJob?.cancel()
                awaitingWakeCommand = false
                _statusBannerMessage.value = outcome.message
                chatDao.insert(ChatMessage(sender = "user", text = query))
                chatDao.insert(ChatMessage(sender = "adis", text = outcome.message))
                speak(outcome.message)
            }, otherwise = { processLegacyUserQuery(query, epoch) })
        }
    }

    private fun processLegacyUserQuery(query: String, epoch: Long) {
        visualError.value = false
        val trimmed = query.trim().replace(Regex("^(?:oye|hola|hey)\\s+adis[,!]?[ ]+", RegexOption.IGNORE_CASE), "")
        if (trimmed.isEmpty()) return

        val pendingContacts = _pendingMultipleContactsAction.value
        if (pendingContacts != null) {
            handleMultipleContactsResponse(trimmed, pendingContacts)
            return
        }

        val pending = _pendingConfirmation.value
        if (pending != null) {
            handleConfirmationResponse(trimmed, pending)
            return
        }

        val pendingTransText = pendingTranscribeText
        if (pendingTransText != null) {
            pendingTranscribeText = null
            val norm = WakeWordMatcher.normalize(trimmed)
            engineScope.launch {
                chatDao.insert(ChatMessage(sender = "user", text = trimmed))
                if (norm.contains("si") || norm.contains("lee") || norm.contains("completo") || norm.contains("dale")) {
                    chatDao.insert(ChatMessage(sender = "adis", text = pendingTransText))
                    speak(pendingTransText)
                } else {
                    speak("De acuerdo.")
                }
            }
            return
        }

        val contactToPlay = pendingPlayAudioAfterFailContact
        if (contactToPlay != null) {
            pendingPlayAudioAfterFailContact = null
            val norm = WakeWordMatcher.normalize(trimmed)
            engineScope.launch {
                chatDao.insert(ChatMessage(sender = "user", text = trimmed))
                if (norm.contains("si") || norm.contains("reproduce") || norm.contains("pon") || norm.contains("dale")) {
                    executePlayAudio(contactToPlay)
                } else {
                    speak("De acuerdo.")
                }
            }
            return
        }

        if (pendingMoreContactsQueue.isNotEmpty()) {
            val norm = WakeWordMatcher.normalize(trimmed)
            if (norm.contains("si") || norm.contains("sigue") || norm.contains("dale") || norm.contains("continua")) {
                val nextKeys = pendingMoreContactsQueue.take(3)
                pendingMoreContactsQueue = pendingMoreContactsQueue.drop(3)
                engineScope.launch {
                    chatDao.insert(ChatMessage(sender = "user", text = trimmed))
                    val allPendings = notificationDao.getPendingNotifications()
                    val nextItems = allPendings.filter { it.sender in nextKeys }
                    val sb = StringBuilder()
                    nextItems.groupBy { it.sender }.forEach { (sender, items) ->
                        val lastItem = items.last()
                        val text = if (lastItem.isVoiceNote) "un audio" else lastItem.messageText
                        sb.append("$sender: $text. ")
                    }
                    if (pendingMoreContactsQueue.isNotEmpty()) {
                        sb.append("¿Sigo?")
                    }
                    val spoken = sb.toString().trim()
                    chatDao.insert(ChatMessage(sender = "adis", text = spoken))
                    speak(spoken) {
                        WakeWordForegroundService.resumeListening()
                    }
                }
                return
            } else if (norm.contains("no") || norm.contains("ya") || norm.contains("cancela")) {
                pendingMoreContactsQueue = emptyList()
                engineScope.launch {
                    chatDao.insert(ChatMessage(sender = "user", text = trimmed))
                    speak("De acuerdo.")
                }
                return
            }
        }

        engineScope.launch {
            val userMsg = ChatMessage(sender = "user", text = trimmed)
            chatDao.insert(userMsg)

            _assistantState.value = AssistantState.THINKING
            _statusBannerMessage.value = "Adis está procesando..."

            // Ayuda local disponible sin API ni conexión a internet.
            val help = WakeWordMatcher.normalize(trimmed)
                .replace(Regex("^(oye|hola)\\s+adis\\s*"), "").trim()
            if (help in setOf("que puedes hacer", "que sabes hacer", "cuales son tus funciones", "ayuda", "comandos")) {
                val summary = "Puedo hacer llamadas, usar WhatsApp, abrir aplicaciones, guardar recordatorios y leer notificaciones. Para preguntas de internet, uso Gemini."
                chatDao.insert(ChatMessage(sender = "adis", text = summary))
                speak(summary)
                _statusBannerMessage.value = null
                return@launch
            }

            // 1° Check MessageIntentParser first
            val onlineFirst = com.example.data.api.OnlineQueryPolicy.routeOnlineFirst(trimmed)
            val msgIntent = if (onlineFirst) null else MessageIntentParser.parse(trimmed)
            if (msgIntent != null) {
                when (msgIntent.actionType) {
                    ActionType.ENVIAR_MENSAJE -> {
                        val contact = msgIntent.contactName
                        val message = msgIntent.text
                        if (!contact.isNullOrBlank() && !message.isNullOrBlank()) {
                            // Usa la misma ruta de confirmación y envío que las órdenes existentes.
                            handleIntentResult(com.example.data.model.AdisIntentResult(
                                tipo = com.example.data.model.IntentType.COMANDO,
                                accion = ActionType.ENVIAR_MENSAJE,
                                contacto = contact,
                                mensaje = message,
                                respuesta = "Preparando mensaje"
                            ))
                        } else {
                            speak("Indícame el contacto y el mensaje")
                        }
                    }
                    ActionType.LEER_MENSAJES -> executeReadMessages(msgIntent.contactName)
                    ActionType.ABRIR_CHAT -> executeOpenChat(msgIntent.contactName)
                    ActionType.REPRODUCIR_AUDIO -> executePlayAudio(msgIntent.contactName)
                    ActionType.TRANSCRIBIR_AUDIO -> executeTranscribeAudio(msgIntent.contactName)
                    ActionType.RESPONDER_MENSAJE -> {
                        val contact = msgIntent.contactName ?: ""
                        val text = msgIntent.text
                        if (text.isNullOrBlank()) {
                            val prompt = "¿Qué mensaje respondo?"
                            chatDao.insert(ChatMessage(sender = "adis", text = prompt))
                            speak(prompt)
                        } else {
                            executeQuickReply(contact, text)
                        }
                    }
                    else -> executeReadMessages(msgIntent.contactName)
                }
                _statusBannerMessage.value = null
                return@launch
            }

            // 2° Check CallIntentParser
            val callIntent = if (onlineFirst) null else CallIntentParser.parse(trimmed)
            if (callIntent != null) {
                val contact = callIntent.contactName
                if (contact == null) {
                    val prompt = when (callIntent.actionType) {
                        ActionType.LLAMADA_NORMAL -> "¿A quién deseas llamar?"
                        ActionType.LLAMADA_WHATSAPP -> "¿A quién deseas llamar por WhatsApp?"
                        ActionType.VIDEOLLAMAR -> "¿A quién deseas videollamar?"
                        else -> "¿A quién deseas llamar?"
                    }
                    chatDao.insert(ChatMessage(sender = "adis", text = prompt))
                    speak(prompt)
                    return@launch
                }
                when (callIntent.actionType) {
                    ActionType.LLAMADA_NORMAL -> executeNormalPhoneCall(contact)
                    ActionType.LLAMADA_WHATSAPP -> executeWhatsAppVoiceCall(contact)
                    ActionType.VIDEOLLAMAR -> executeWhatsAppVideoCall(contact)
                    else -> executeNormalPhoneCall(contact)
                }
                _statusBannerMessage.value = null
                return@launch
            }

            // 3° Check LocalIntentRouter
            val localResult = if (onlineFirst) null else localRouter.route(trimmed)

            if (localResult != null && localResult.confidence >= 0.8f) {
                if (localResult.accion != ActionType.NINGUNA) {
                    val dispatched = localRouter.executePhoneAction(localResult.accion, localResult.mensaje)
                    val message = if (dispatched) "Solicitud enviada a Android; verifica la aplicación de destino." else "Android no pudo ejecutar la acción local."
                    chatDao.insert(ChatMessage(sender = "adis", text = message, isError = !dispatched))
                    speak(message)
                    _statusBannerMessage.value = message
                    return@launch
                }
                chatDao.insert(ChatMessage(sender = "adis", text = localResult.respuesta))
                speak(localResult.respuesta)
                _statusBannerMessage.value = null
                return@launch
            }

            // Unknown imperative local requests must never leak into the generative fallback.
            val commandPrefix = Regex("^(?:por favor )?(?:manda|mandale|envia|enviale|escribe|escribele|responde|contesta|contestale|lee|leeme|revisa|reproduce|transcribe|abre|inicia|llama|marca|pon|enciende|apaga|sube|baja|corta|cuelga)\\b")
            if (commandPrefix.containsMatchIn(WakeWordMatcher.normalize(trimmed)) || !com.example.data.api.OnlineQueryPolicy.isExplicitExternalRequest(trimmed)) {
                val clarification = "No entendí todos los datos de la orden local. Especifica una sola acción; no la enviaré a Gemini."
                chatDao.insert(ChatMessage(sender = "adis", text = clarification))
                speak(clarification)
                _statusBannerMessage.value = clarification
                return@launch
            }

            // 4° Fallback to Gemini
            WakeWordForegroundService.resumeListening()
            val result = geminiManager.processUserQuery(trimmed, emptyList())
            if (epoch != interactionEpoch) return@launch // A newer wake/command owns the dialog.

            result.onSuccess { intentResult ->
                handleIntentResult(intentResult)
            }.onFailure { error ->
                visualError.value = true
                // Un error no debe abrir otra sesión de escucha ni repetir la pregunta.
                wakeWordTimeoutJob?.cancel()
                voiceManager.stopListening()
                val fallbackText = "Gemini no respondió: ${error.message?.take(135) ?: "Error de conexión"}."
                _statusBannerMessage.value = "Gemini: ${error.message ?: "Error de conexión"}"
                chatDao.insert(ChatMessage(sender = "adis", text = fallbackText, isError = true))
                speak(fallbackText) {
                    // Regresar solamente a la espera de la palabra de activación.
                    _assistantState.value = AssistantState.IDLE
                    WakeWordForegroundService.resumeListening()
                }
            }
        }
    }

    private suspend fun resolveSenderMatch(targetContact: String?, itemSender: String): Boolean {
        if (targetContact.isNullOrBlank()) return true
        val normTarget = WakeWordMatcher.normalize(targetContact)
        val normSender = WakeWordMatcher.normalize(itemSender)

        val realName = contactAliasDao.getRealName(targetContact.trim()) ?: contactAliasDao.getRealName(normTarget)
        if (!realName.isNullOrBlank()) {
            val normReal = WakeWordMatcher.normalize(realName)
            if (normSender.contains(normReal) || normReal.contains(normSender)) return true
        }

        if (normSender == normTarget || normSender.contains(normTarget) || normTarget.contains(normSender)) return true

        val targetWords = normTarget.split(" ").filter { it.length >= 3 }
        val senderWords = normSender.split(" ").filter { it.length >= 3 }

        if (targetWords.isNotEmpty() && senderWords.isNotEmpty()) {
            val targetMatchesSender = targetWords.all { tw -> senderWords.any { sw -> sw.contains(tw) || tw.contains(sw) } }
            val senderMatchesTarget = senderWords.all { sw -> targetWords.any { tw -> tw.contains(sw) || tw.contains(sw) } }
            if (targetMatchesSender || senderMatchesTarget) return true
        }
        return false
    }

    private fun executeReadMessages(contact: String? = null) {
        engineScope.launch {
            if (!AdisNotificationListenerService.isNotificationListenerEnabled(context)) {
                val msg = "Activa el acceso a notificaciones"
                chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                speak(msg)
                try {
                    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {}
                return@launch
            }

            val activeNotifs = AdisNotificationListenerService.getActiveStatusBarNotifications() ?: emptyArray()
            val activeKeys = activeNotifs.map { it.key }.toSet()
            val allPendings = notificationDao.getPendingNotifications()
            val validPendings = allPendings.filter { item ->
                (item.notificationKey.isEmpty() || item.notificationKey in activeKeys) &&
                resolveSenderMatch(contact, item.sender)
            }

            if (validPendings.isEmpty()) {
                val msg = "No tienes pendientes"
                chatDao.insert(ChatMessage(sender = "adis", text = msg))
                actionLogDao.insert(ActionLog(action = "Leer mensajes", detail = "Sin pendientes", success = true))
                speak(msg)
                return@launch
            }

            if (!contact.isNullOrBlank()) {
                val toRead = validPendings.take(5)
                val extra = validPendings.size - toRead.size
                val sb = StringBuilder()
                toRead.forEach { item ->
                    if (item.isVoiceNote) {
                        sb.append("un audio de ${item.sender}. ")
                    } else {
                        sb.append("${item.sender}: ${item.messageText}. ")
                    }
                }
                if (extra > 0) sb.append("y $extra más.")
                val spoken = sb.toString().trim()
                chatDao.insert(ChatMessage(sender = "adis", text = spoken, actionType = "leer_mensajes"))
                actionLogDao.insert(ActionLog(action = "Leer mensajes", detail = "$contact (${validPendings.size})", success = true))
                speak(spoken)
            } else {
                val grouped = validPendings.groupBy { it.sender }
                val entries = grouped.entries.toList()
                val contactsToRead = entries.take(3)
                val remainingContacts = entries.drop(3)

                val sb = StringBuilder()
                contactsToRead.forEach { (sender, items) ->
                    val lastItem = items.last()
                    val text = if (lastItem.isVoiceNote) "un audio" else lastItem.messageText
                    sb.append("$sender: $text. ")
                }
                if (remainingContacts.isNotEmpty()) {
                    sb.append("¿Sigo?")
                    pendingMoreContactsQueue = remainingContacts.map { it.key }
                } else {
                    pendingMoreContactsQueue = emptyList()
                }
                val spoken = sb.toString().trim()
                chatDao.insert(ChatMessage(sender = "adis", text = spoken, actionType = "leer_mensajes"))
                actionLogDao.insert(ActionLog(action = "Leer mensajes", detail = "Resumen (${contactsToRead.size})", success = true))
                speak(spoken) {
                    if (pendingMoreContactsQueue.isNotEmpty()) {
                        startListening()
                    }
                }
            }
        }
    }

    private fun executeOpenChat(contact: String?) {
        engineScope.launch {
            var targetContact = contact
            if (targetContact.isNullOrBlank()) {
                val pendings = notificationDao.getPendingNotifications()
                targetContact = pendings.lastOrNull()?.sender
            }
            if (targetContact.isNullOrBlank()) {
                val msg = "No tienes pendientes"
                chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                speak(msg)
                return@launch
            }

            speak("Abriendo")
            val result = withContext(Dispatchers.IO) {
                whatsAppController.openChat(targetContact)
            }

            when (result) {
                is WhatsAppActionResult.Success -> {
                    chatDao.insert(ChatMessage(sender = "adis", text = "Chat abierto", actionType = "abrir_chat"))
                    actionLogDao.insert(ActionLog(action = "Abrir chat", detail = targetContact, success = true))
                }
                is WhatsAppActionResult.MultipleContactsFound -> {
                    handleMultipleContactsFound(ActionType.ABRIR_CHAT, result.contacts)
                }
                is WhatsAppActionResult.ContactNotFound -> {
                    val pendings = notificationDao.getPendingNotifications()
                    val matching = pendings.firstOrNull { resolveSenderMatch(targetContact, it.sender) }
                    if (matching != null && matching.notificationKey.isNotEmpty()) {
                        chatDao.insert(ChatMessage(sender = "adis", text = "Abriendo chat", actionType = "abrir_chat"))
                    } else {
                        val msg = "No encontré a $targetContact"
                        chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                        speak(msg)
                    }
                }
                else -> {
                    val msg = "No se pudo abrir el chat"
                    chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                }
            }
        }
    }

    private fun executePlayAudio(contact: String?) {
        engineScope.launch {
            if (!AdisAccessibilityService.isAccessibilityEnabled(context)) {
                val msg = "Activa la accesibilidad"
                chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                speak(msg)
                try {
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {}
                return@launch
            }

            val pendings = notificationDao.getPendingNotifications()
            val voicePendings = pendings.filter { it.isVoiceNote && resolveSenderMatch(contact, it.sender) }
            val targetAudio = voicePendings.lastOrNull()
            if (targetAudio == null) {
                speak("No encontré un audio identificado de ese contacto")
                return@launch
            }

            if (targetAudio == null) {
                val msg = "No tienes audios pendientes"
                chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                speak(msg)
                return@launch
            }

            val senderName = targetAudio.sender
            val duration = targetAudio.durationSec

            withContext(Dispatchers.IO) {
                whatsAppController.openChat(senderName)
            }
            AdisAccessibilityService.triggerPendingAudioPlay(senderName, duration)
            chatDao.insert(ChatMessage(sender = "adis", text = "Reproduciendo audio", actionType = "reproducir_audio"))
            actionLogDao.insert(ActionLog(action = "Reproducir audio", detail = senderName, success = true))
        }
    }

    private fun executeTranscribeAudio(contact: String?) {
        engineScope.launch {
            if (!WhatsAppAudioHelper.hasVoiceNotesAccess(context)) {
                val msg = "Necesito acceso a tus audios"
                chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                speak(msg)
                try {
                    val intent = Intent(context, MainActivity::class.java).apply {
                        putExtra("request_voice_notes_access", true)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {}
                return@launch
            }

            val pendings = notificationDao.getPendingNotifications()
            val voicePendings = pendings.filter { it.isVoiceNote && resolveSenderMatch(contact, it.sender) }
            val targetAudio = voicePendings.lastOrNull()
            if (targetAudio == null) {
                speak("No encontré un audio identificado de ese contacto")
                return@launch
            }

            _assistantState.value = AssistantState.THINKING
            _statusBannerMessage.value = "Transcribiendo..."

            val file = withContext(Dispatchers.IO) {
                val timestamp = targetAudio?.timestamp ?: System.currentTimeMillis()
                WhatsAppAudioHelper.findRecentOpusFile(context, timestamp)
            }

            if (file == null) {
                _assistantState.value = AssistantState.IDLE
                _statusBannerMessage.value = null
                pendingPlayAudioAfterFailContact = targetAudio?.sender ?: contact
                val msg = "No encontré el audio"
                chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                speak(msg) {
                    speak("¿Lo reproduzco?") {
                        startListening()
                    }
                }
                return@launch
            }

            val result = WhatsAppAudioHelper.transcribeAudioFile(context, file, _settings.value.customApiKey)
            _assistantState.value = AssistantState.IDLE
            _statusBannerMessage.value = null

            result.onSuccess { transcript ->
                val wordsCount = transcript.split(Regex("\\s+")).size
                if (wordsCount <= 40) {
                    chatDao.insert(ChatMessage(sender = "adis", text = transcript, actionType = "transcribir_audio"))
                    actionLogDao.insert(ActionLog(action = "Transcribir audio", detail = "Transcripción completada", success = true))
                    speak(transcript)
                } else {
                    val summaryResult = geminiManager.processUserQuery("Resume en 2 frases: $transcript", emptyList())
                    val summary = summaryResult.getOrNull()?.respuesta ?: transcript.take(150)
                    pendingTranscribeText = transcript
                    val spoken = "Resumen: $summary. ¿Lo leo completo?"
                    chatDao.insert(ChatMessage(sender = "adis", text = spoken, actionType = "transcribir_audio"))
                    speak(spoken) {
                        startListening()
                    }
                }
            }.onFailure { failure ->
                pendingPlayAudioAfterFailContact = targetAudio?.sender ?: contact
                val msg = "No pude transcribir el audio: ${failure.message ?: "Error del proveedor"}"
                chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                speak(msg) {
                    speak("¿Lo reproduzco?") {
                        startListening()
                    }
                }
            }
        }
    }

    private fun handleMultipleContactsFound(
        actionType: ActionType,
        contacts: List<String>,
        messageText: String? = null
    ) {
        _pendingMultipleContactsAction.value = PendingMultipleContactsAction(
            actionType = actionType,
            contacts = contacts,
            message = messageText
        )
        val namesSpoken = if (contacts.size == 2) {
            "${contacts[0]} y ${contacts[1]}"
        } else {
            contacts.dropLast(1).joinToString(", ") + " y " + contacts.last()
        }
        val prompt = "Encontré varios contactos: $namesSpoken. ¿A cuál?"
        engineScope.launch {
            chatDao.insert(ChatMessage(sender = "adis", text = prompt))
        }
        speak(prompt) {
            startListening()
        }
    }

    private fun handleMultipleContactsResponse(
        response: String,
        pending: PendingMultipleContactsAction
    ) {
        val trimmed = response.trim()
        val normResp = WakeWordMatcher.normalize(trimmed)

        if (normResp.contains("cancel") || normResp == "no" || normResp.contains("ningun")) {
            _pendingMultipleContactsAction.value = null
            val cancelMsg = "Envío cancelado."
            engineScope.launch {
                chatDao.insert(ChatMessage(sender = "user", text = trimmed))
                chatDao.insert(ChatMessage(sender = "adis", text = cancelMsg))
            }
            speak(cancelMsg)
            return
        }

        var selectedIndex: Int? = null

        when {
            normResp.contains("primero") || normResp == "el 1" || normResp == "1" || normResp == "uno" -> selectedIndex = 0
            normResp.contains("segundo") || normResp == "el 2" || normResp == "2" || normResp == "dos" -> selectedIndex = 1
            normResp.contains("tercero") || normResp == "el 3" || normResp == "3" || normResp == "tres" -> selectedIndex = 2
            normResp.contains("cuarto") || normResp == "el 4" || normResp == "4" || normResp == "cuatro" -> selectedIndex = 3
            normResp.contains("quinto") || normResp == "el 5" || normResp == "5" || normResp == "cinco" -> selectedIndex = 4
            normResp.contains("ultimo") -> selectedIndex = pending.contacts.lastIndex
        }

        if (selectedIndex == null) {
            for ((idx, contactName) in pending.contacts.withIndex()) {
                val normContact = WakeWordMatcher.normalize(contactName)
                if (normResp == normContact ||
                    normResp.contains(normContact) ||
                    normContact.contains(normResp) ||
                    normContact.split(" ").any { w -> w.length >= 3 && normResp.contains(w) }
                ) {
                    selectedIndex = idx
                    break
                }
            }
        }

        if (selectedIndex != null && selectedIndex in pending.contacts.indices) {
            val selectedContact = pending.contacts[selectedIndex]
            _pendingMultipleContactsAction.value = null

            engineScope.launch {
                chatDao.insert(ChatMessage(sender = "user", text = trimmed))
                when (pending.actionType) {
                    ActionType.ENVIAR_MENSAJE -> {
                        val message = pending.message ?: ""
                        if (_settings.value.confirmBeforeSending) {
                            _pendingConfirmation.value = PendingMessageConfirmation(selectedContact, message)
                            val confirmPrompt = "¿Envío a $selectedContact: \"$message\"?"
                            chatDao.insert(ChatMessage(sender = "adis", text = confirmPrompt))
                            speak(confirmPrompt)
                        } else {
                            executeSendMessage(selectedContact, message)
                        }
                    }
                    ActionType.ABRIR_CHAT -> {
                        executeOpenChat(selectedContact)
                    }
                    ActionType.REPRODUCIR_AUDIO -> {
                        executePlayAudio(selectedContact)
                    }
                    ActionType.TRANSCRIBIR_AUDIO -> {
                        executeTranscribeAudio(selectedContact)
                    }
                    ActionType.LEER_MENSAJES -> {
                        executeReadMessages(selectedContact)
                    }
                    ActionType.LLAMADA_NORMAL -> {
                        executeNormalPhoneCall(selectedContact)
                    }
                    ActionType.LLAMADA_WHATSAPP -> {
                        executeWhatsAppVoiceCall(selectedContact)
                    }
                    ActionType.VIDEOLLAMAR -> {
                        executeWhatsAppVideoCall(selectedContact)
                    }
                    else -> {
                        executeSendMessage(selectedContact, pending.message ?: "")
                    }
                }
            }
        } else {
            val notUnderstood = "No entendí. Dime el nombre."
            engineScope.launch {
                chatDao.insert(ChatMessage(sender = "user", text = trimmed))
                chatDao.insert(ChatMessage(sender = "adis", text = notUnderstood))
            }
            speak(notUnderstood)
        }
    }

    private fun handleConfirmationResponse(response: String, pending: PendingMessageConfirmation) {
        val lower = response.lowercase().trim()
        _pendingConfirmation.value = null

        val isAffirmative = lower.contains("sí") || lower.contains("si") ||
                lower.contains("confirmo") || lower.contains("envíalo") ||
                lower.contains("mandalo") || lower.contains("dale") || lower.contains("ok")

        if (isAffirmative) {
            engineScope.launch {
                chatDao.insert(ChatMessage(sender = "user", text = "Sí"))
                executeSendMessage(pending.contact, pending.message)
            }
        } else {
            engineScope.launch {
                chatDao.insert(ChatMessage(sender = "user", text = response))
                chatDao.insert(ChatMessage(sender = "adis", text = "Cancelado."))
            }
            speak("Cancelado.")
        }
    }

    private fun handleIntentResult(intent: AdisIntentResult) {
        engineScope.launch {
            when (intent.tipo) {
                IntentType.SOLO_ACTIVACION -> {
                    speak(intent.respuesta)
                }
                IntentType.PREGUNTA -> {
                    chatDao.insert(ChatMessage(sender = "adis", text = intent.respuesta))
                    speak(intent.respuesta)
                }
                IntentType.COMANDO -> {
                    executeCommand(intent)
                }
            }
        }
    }

    private suspend fun executeCommand(intent: AdisIntentResult) {
        when (intent.accion) {
            ActionType.ENVIAR_MENSAJE -> {
                val contact = intent.contacto
                val message = intent.mensaje
                if (contact.isNullOrBlank()) {
                    speak("¿A quién?")
                    return
                }
                if (message.isNullOrBlank()) {
                    speak("¿Qué mensaje?")
                    return
                }
                if (_settings.value.confirmBeforeSending) {
                    _pendingConfirmation.value = PendingMessageConfirmation(contact, message)
                    speak("¿Envío a $contact?")
                } else {
                    executeSendMessage(contact, message)
                }
            }
            ActionType.LLAMADA_NORMAL -> {
                val contact = intent.contacto
                if (contact.isNullOrBlank()) { speak("¿A quién?"); return }
                executeNormalPhoneCall(contact)
            }
            ActionType.LLAMADA_WHATSAPP -> {
                val contact = intent.contacto
                if (contact.isNullOrBlank()) { speak("¿A quién?"); return }
                executeWhatsAppVoiceCall(contact)
            }
            ActionType.VIDEOLLAMAR -> {
                val contact = intent.contacto
                if (contact.isNullOrBlank()) { speak("¿A quién?"); return }
                executeWhatsAppVideoCall(contact)
            }
            ActionType.LEER_MENSAJES -> {
                executeReadMessages(intent.contacto)
            }
            ActionType.ABRIR_CHAT -> {
                executeOpenChat(intent.contacto)
            }
            ActionType.REPRODUCIR_AUDIO -> {
                executePlayAudio(intent.contacto)
            }
            ActionType.TRANSCRIBIR_AUDIO -> {
                executeTranscribeAudio(intent.contacto)
            }
            ActionType.RESPONDER_MENSAJE -> {
                val contact = intent.contacto ?: ""
                val replyText = intent.mensaje
                if (replyText.isNullOrBlank()) {
                    speak("¿Qué respuesta?")
                    return
                }
                executeQuickReply(contact, replyText)
            }
            else -> {
                chatDao.insert(ChatMessage(sender = "adis", text = intent.respuesta))
                speak(intent.respuesta)
            }
        }
    }

    private fun executeSendMessage(contact: String, messageText: String) {
        engineScope.launch {
            val result = withContext(Dispatchers.IO) {
                whatsAppController.sendMessage(contact, messageText)
            }
            when (result) {
                is WhatsAppActionResult.Success -> {
                    val confirmation = "Mensaje preparado en WhatsApp; verifica el envío en la aplicación"
                    chatDao.insert(ChatMessage(sender = "adis", text = confirmation, actionType = "enviar_mensaje"))
                    actionLogDao.insert(ActionLog(action = "Enviar mensaje", detail = "A $contact", success = true))
                    speak(confirmation)
                }
                is WhatsAppActionResult.MultipleContactsFound -> {
                    handleMultipleContactsFound(ActionType.ENVIAR_MENSAJE, result.contacts, messageText)
                }
                is WhatsAppActionResult.ContactNotFound -> {
                    val msg = "No encontré a ${result.name}"
                    chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                    speak(msg)
                }
                else -> {
                    val msg = "Error al enviar"
                    chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                    speak(msg)
                }
            }
        }
    }

    private fun executeNormalPhoneCall(contact: String) {
        engineScope.launch {
            val result = withContext(Dispatchers.IO) {
                PhoneCallController(application).makePhoneCall(contact)
            }
            when (result) {
                is PhoneCallResult.Success -> {
                    val spokenMessage = result.message
                    chatDao.insert(ChatMessage(sender = "adis", text = spokenMessage, actionType = "llamar_normal"))
                    actionLogDao.insert(ActionLog(action = "Llamada", detail = contact, success = true))
                    speak(spokenMessage)
                }
                is PhoneCallResult.MultipleContactsFound -> {
                    handleMultipleContactsFound(ActionType.LLAMADA_NORMAL, result.contacts)
                }
                else -> {
                    val msg = "No se pudo llamar"
                    chatDao.insert(ChatMessage(sender = "adis", text = msg, isError = true))
                    speak(msg)
                }
            }
        }
    }

    private fun executeWhatsAppVoiceCall(contact: String) {
        engineScope.launch {
            val (result, _) = withContext(Dispatchers.IO) {
                whatsAppController.makeVoiceCall(contact)
            }
            when (result) {
                is WhatsAppActionResult.Success -> {
                    speak("Solicitud de llamada enviada a WhatsApp; verifica en la aplicación")
                }
                is WhatsAppActionResult.MultipleContactsFound -> {
                    handleMultipleContactsFound(ActionType.LLAMADA_WHATSAPP, result.contacts)
                }
                else -> {
                    speak("No se pudo llamar")
                }
            }
        }
    }

    private fun executeWhatsAppVideoCall(contact: String) {
        engineScope.launch {
            val (result, _) = withContext(Dispatchers.IO) {
                whatsAppController.makeVideoCall(contact)
            }
            when (result) {
                is WhatsAppActionResult.Success -> {
                    speak("Solicitud de videollamada enviada a WhatsApp; verifica en la aplicación")
                }
                is WhatsAppActionResult.MultipleContactsFound -> {
                    handleMultipleContactsFound(ActionType.VIDEOLLAMAR, result.contacts)
                }
                else -> {
                    speak("No se pudo videollamar")
                }
            }
        }
    }

    private fun executeQuickReply(contact: String, replyText: String) {
        engineScope.launch {
            val replied = withContext(Dispatchers.IO) {
                AdisNotificationListenerService.replyToNotification(context, contact, replyText)
            }
            if (replied) {
                speak("Respuesta solicitada a WhatsApp; verifica su entrega en la aplicación")
            } else {
                executeSendMessage(contact, replyText)
            }
        }
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        val spokenText = com.example.data.api.OnlineQueryPolicy.spokenAnswer(text)
        _assistantState.value = AssistantState.SPEAKING
        if (onDone != null) {
            voiceManager.speak(spokenText) {
                _assistantState.value = AssistantState.IDLE
                onDone.invoke()
            }
        } else {
            voiceManager.speak(spokenText) {
                _assistantState.value = AssistantState.IDLE
                WakeWordForegroundService.resumeListening()
            }
        }
    }

    companion object {
        @Volatile
        private var instance: AdisEngine? = null

        fun getInstance(context: Context): AdisEngine {
            return instance ?: synchronized(this) {
                instance ?: AdisEngine(context.applicationContext as Application).also { instance = it }
            }
        }
    }
}
