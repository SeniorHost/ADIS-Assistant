package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AdisDatabase
import com.example.data.model.AssistantState
import com.example.data.model.UserSettings
import com.example.engine.AdisEngine
import com.example.service.AdisAccessibilityService
import com.example.service.AdisNotificationListenerService
import com.example.service.WakeWordForegroundService
import com.example.util.CrashLogger
import com.example.voice.VoskModelManager
import com.example.voice.VoskModelStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@androidx.compose.runtime.Immutable
data class PendingMessageConfirmation(
    val contact: String,
    val message: String
)

@androidx.compose.runtime.Immutable
data class PendingMultipleContactsAction(
    val actionType: com.example.data.model.ActionType,
    val contacts: List<String>,
    val message: String? = null
)

@androidx.compose.runtime.Immutable
data class PermissionStatus(
    val hasMic: Boolean = false,
    val hasNotifications: Boolean = false,
    val hasContacts: Boolean = false,
    val isWakeWordServiceRunning: Boolean = false,
    val hasNotificationAccess: Boolean = false,
    val hasAccessibilityAccess: Boolean = false,
    val isBatteryOptimizationsIgnored: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasCallPhone: Boolean = false,
    val hasCamera: Boolean = false,
    val hasAnswerCalls: Boolean = false
)

class AdisViewModel(application: Application) : AndroidViewModel(application) {

    val engine = AdisEngine.getInstance(application)

    private val db = AdisDatabase.getInstance(application)
    private val chatDao = db.chatDao()
    private val actionLogDao = db.actionLogDao()

    val wakeWordListeningState: StateFlow<String> = WakeWordForegroundService.listeningState

    // Throttled / debounced last heard text (max every 300ms) to prevent recomposition storms
    val wakeWordLastHeardText: StateFlow<String> = WakeWordForegroundService.lastHeardText
        .debounce(300L)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Ninguno")

    val wakeWordLastErrorCode: StateFlow<String> = WakeWordForegroundService.lastErrorCode

    val voskModelStatus: StateFlow<VoskModelStatus> = VoskModelManager.status
    val downloadingType: StateFlow<VoskModelManager.ModelType?> = VoskModelManager.downloadingType
    val installedTypes: StateFlow<Set<VoskModelManager.ModelType>> = VoskModelManager.installedTypes
    val selectedType: StateFlow<VoskModelManager.ModelType?> = VoskModelManager.selectedType
    val incompatibleTypes: StateFlow<Set<VoskModelManager.ModelType>> = VoskModelManager.incompatibleTypes

    private val _latestCrashLog = MutableStateFlow<String?>(null)
    val latestCrashLog: StateFlow<String?> = _latestCrashLog.asStateFlow()

    val chatMessages = chatDao.getAllMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentActionLogs = actionLogDao.getRecentLogs(50)
        .map { logs -> logs.take(20) } // Limit to top 20 logs in VM
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<UserSettings> = engine.settings
    val assistantState: StateFlow<AssistantState> = engine.assistantState
    val pendingConfirmation: StateFlow<PendingMessageConfirmation?> = engine.pendingConfirmation
    val pendingMultipleContactsAction: StateFlow<PendingMultipleContactsAction?> = engine.pendingMultipleContactsAction
    val statusBannerMessage: StateFlow<String?> = engine.statusBannerMessage
    val audioLevel: StateFlow<Float> = engine.audioLevel

    val requestContactsPermissionEvent = engine.requestContactsPermissionEvent

    val voiceManager = engine.voiceManager
    val whatsAppController = engine.whatsAppController

    private val _permissions = MutableStateFlow(PermissionStatus())
    val permissions: StateFlow<PermissionStatus> = _permissions.asStateFlow()

    init {
        checkPermissions()
        checkVoskModelStatus()
    }

    fun checkVoskModelStatus() {
        VoskModelManager.checkModelStatus(getApplication())
    }

    fun downloadVoskModel(
        type: VoskModelManager.ModelType = VoskModelManager.ModelType.SMALL,
        allowMobileData: Boolean = false
    ) {
        VoskModelManager.downloadModel(getApplication(), type, allowMobileData)
    }

    fun resumeVoskDownload(type: VoskModelManager.ModelType = VoskModelManager.ModelType.SMALL) {
        VoskModelManager.resumeDownload(getApplication(), type)
    }

    fun cancelVoskDownload() {
        VoskModelManager.cancelDownload(getApplication())
    }

    fun repairVoskModel(type: VoskModelManager.ModelType = VoskModelManager.ModelType.SMALL) {
        VoskModelManager.repairModel(getApplication(), type)
    }

    fun selectVoskModel(type: VoskModelManager.ModelType) {
        VoskModelManager.selectModel(getApplication(), type)
    }

    fun deleteVoskModel(type: VoskModelManager.ModelType) {
        VoskModelManager.deleteModel(getApplication(), type)
    }

    fun setModelIncompatible(type: VoskModelManager.ModelType, incompatible: Boolean) {
        VoskModelManager.setModelIncompatible(getApplication(), type, incompatible)
    }

    fun updateConfirmBeforeSending(enabled: Boolean) {
        engine.updateConfirmBeforeSending(enabled)
    }

    fun updateCustomApiKey(apiKey: String) {
        engine.updateCustomApiKey(apiKey)
    }

    fun updateWakeWordEnabled(enabled: Boolean) {
        engine.updateWakeWordEnabled(enabled)
    }

    fun checkPermissions() {
        val context = getApplication<Application>()

        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val hasNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        val isServiceRunning = WakeWordForegroundService.isServiceRunning.value
        val hasNotificationAccess = AdisNotificationListenerService.isNotificationListenerEnabled(context)
        val hasAccessibilityAccess = AdisAccessibilityService.isAccessibilityEnabled(context)

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isBatteryIgnored = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && powerManager != null) {
            powerManager.isIgnoringBatteryOptimizations(context.packageName)
        } else {
            true
        }

        val hasOverlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }

        val hasCallPhone = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        _permissions.value = PermissionStatus(
            hasMic = hasMic,
            hasNotifications = hasNotifications,
            hasContacts = hasContacts,
            isWakeWordServiceRunning = isServiceRunning,
            hasNotificationAccess = hasNotificationAccess,
            hasAccessibilityAccess = hasAccessibilityAccess,
            isBatteryOptimizationsIgnored = isBatteryIgnored,
            hasOverlayPermission = hasOverlay,
            hasCallPhone = hasCallPhone,
            hasCamera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
            hasAnswerCalls = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED
        )

        refreshCrashLog()
    }

    fun refreshCrashLog() {
        viewModelScope.launch(Dispatchers.IO) {
            _latestCrashLog.value = CrashLogger.getLatestCrashLog(getApplication())
        }
    }

    fun clearCrashLog() {
        viewModelScope.launch(Dispatchers.IO) {
            CrashLogger.clearCrashLog(getApplication())
            _latestCrashLog.value = null
        }
    }

    fun copyCrashLog() {
        CrashLogger.copyCrashToClipboard(getApplication())
    }

    fun toggleListening() {
        engine.toggleListening()
    }

    fun startListening() {
        engine.startListening()
    }

    fun testWakeWord() {
        engine.testWakeWord()
    }

    fun processUserQuery(query: String) {
        engine.processUserQuery(query)
    }

    fun confirmPendingMessage() {
        engine.confirmPendingMessage()
    }

    fun cancelPendingMessage() {
        engine.cancelPendingMessage()
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        engine.speak(text, onDone)
    }

    fun toggleWakeWordService(context: Context) {
        try {
            if (_permissions.value.isWakeWordServiceRunning) {
                WakeWordForegroundService.stopService(context)
            } else {
                WakeWordForegroundService.startService(context)
            }
        } catch (_: Exception) {}
    }

    fun clearChatHistory() {
        engine.clearChatHistory()
    }

    fun clearActionLogs() {
        engine.clearActionLogs()
    }
}
