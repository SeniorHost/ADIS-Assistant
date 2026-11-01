package com.example.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.data.local.AdisDatabase
import com.example.data.model.WhatsAppNotificationItem
import com.example.util.WhatsAppMessageClassifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class AdisNotificationListenerService : NotificationListenerService() {

    companion object {
        private const val TAG = "AdisNotificationService"

        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

        val pendingReplyActions = ConcurrentHashMap<String, Notification.Action>()

        fun isNotificationListenerEnabled(context: Context): Boolean {
            val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
            return enabledPackages.contains(context.packageName)
        }

        private var activeInstance: AdisNotificationListenerService? = null

        fun getActiveStatusBarNotifications(): Array<StatusBarNotification>? {
            return activeInstance?.activeNotifications
        }

        fun replyToNotification(context: Context, senderName: String, replyText: String): Boolean {
            // Fail closed: never choose an arbitrary notification when the recipient is unknown.
            val exactMatches = pendingReplyActions.entries.filter {
                it.key.equals(senderName.trim(), ignoreCase = true)
            }
            if (exactMatches.size != 1) return false
            val action = exactMatches.single().value

            val remoteInputs = action.remoteInputs ?: return false
            val bundle = Bundle()
            for (input in remoteInputs) {
                bundle.putCharSequence(input.resultKey, replyText)
            }

            val replyIntent = Intent()
            RemoteInput.addResultsToIntent(remoteInputs, replyIntent, bundle)
            try {
                action.actionIntent.send(context, 0, replyIntent)
                Log.d(TAG, "Respuesta enviada con RemoteInput a $senderName")
                return true
            } catch (e: Exception) {
                Log.e(TAG, "Error enviando RemoteInput: ${e.message}", e)
                return false
            }
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
        _isServiceConnected.value = true
        Log.d(TAG, "AdisNotificationListenerService conectado")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (activeInstance == this) activeInstance = null
        _isServiceConnected.value = false
        Log.d(TAG, "AdisNotificationListenerService desconectado")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val packageName = sbn.packageName ?: return

        if (packageName == "com.whatsapp" || packageName == "com.whatsapp.w4b") {
            val extras = sbn.notification.extras ?: return
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""

            if (title.isEmpty() || (text.isEmpty() && !extras.containsKey(Notification.EXTRA_MESSAGES)) ||
                text.contains("mensajes nuevos", ignoreCase = true) ||
                text.contains("revisando si hay mensajes", ignoreCase = true)
            ) {
                return
            }

            val replyAction = findQuickReplyAction(sbn.notification)
            if (replyAction != null) {
                pendingReplyActions[title] = replyAction
                pendingReplyActions[sbn.key] = replyAction
            }

            val extractedMessages = extractMessagesFromNotification(sbn.notification, title, text, sbn.postTime)
            if (extractedMessages.isEmpty()) return

            serviceScope.launch {
                try {
                    val db = AdisDatabase.getInstance(applicationContext)
                    db.notificationDao().deleteOlderThan(System.currentTimeMillis() - 48L * 3600L * 1000L)

                    for ((senderName, msgBody, isVoice, duration, msgTimestamp) in extractedMessages) {
                        val minTime = msgTimestamp - 2000L
                        val maxTime = msgTimestamp + 2000L
                        val exists = db.notificationDao().existsRecent(senderName, msgBody, minTime, maxTime, sbn.key)
                        if (exists == 0) {
                            val item = WhatsAppNotificationItem(
                                sender = senderName,
                                messageText = msgBody,
                                timestamp = msgTimestamp,
                                notificationKey = sbn.key,
                                canReply = replyAction != null,
                                isPending = true,
                                isVoiceNote = isVoice,
                                durationSec = duration
                            )
                            db.notificationDao().insert(item)
                            Log.d(TAG, "Notificación guardada: $senderName -> '$msgBody' (audio=$isVoice, dur=$duration)")
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error guardando notificación en DB: ${e.message}")
                }
            }
        }
    }

    private data class ParsedMessage(
        val sender: String,
        val text: String,
        val isVoiceNote: Boolean,
        val durationSec: Int,
        val timestamp: Long
    )

    private fun extractMessagesFromNotification(
        notification: Notification,
        title: String,
        fallbackText: String,
        sbnPostTime: Long
    ): List<ParsedMessage> {
        val results = mutableListOf<ParsedMessage>()
        val extras = notification.extras ?: return results
        val defaultTimestamp = sbnPostTime.takeIf { it > 0 } ?: System.currentTimeMillis()

        // 1. Probar MessagingStyle EXTRA_MESSAGES
        val messagesParcel = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!messagesParcel.isNullOrEmpty()) {
            for (p in messagesParcel) {
                if (p is Bundle) {
                    val msgText = p.getCharSequence("text")?.toString()?.trim() ?: ""
                    var sender = p.getCharSequence("sender")?.toString()?.trim()
                    if (sender.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val senderPerson = p.getParcelable<android.app.Person>("sender_person")
                        sender = senderPerson?.name?.toString()?.trim()
                    }
                    val finalSender = if (!sender.isNullOrBlank()) sender else title
                    val timeVal = try { p.getLong("time") } catch (_: Exception) { 0L }
                    val msgTimestamp = if (timeVal > 0) timeVal else defaultTimestamp
                    if (msgText.isNotBlank()) {
                        val analysis = WhatsAppMessageClassifier.analyzeContent(msgText)
                        results.add(ParsedMessage(finalSender, analysis.mappedText, analysis.isVoiceNote, analysis.durationSec, msgTimestamp))
                    }
                }
            }
        }

        // 2. Si no hay EXTRA_MESSAGES, probar EXTRA_TEXT_LINES (InboxStyle)
        if (results.isEmpty()) {
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            if (!lines.isNullOrEmpty()) {
                for (line in lines) {
                    val lineStr = line?.toString()?.trim() ?: continue
                    if (lineStr.isNotBlank()) {
                        val colonIdx = lineStr.indexOf(":")
                        val (sender, content) = if (colonIdx > 0 && colonIdx < 30) {
                            Pair(lineStr.substring(0, colonIdx).trim(), lineStr.substring(colonIdx + 1).trim())
                        } else {
                            Pair(title, lineStr)
                        }
                        val analysis = WhatsAppMessageClassifier.analyzeContent(content)
                        results.add(ParsedMessage(sender, analysis.mappedText, analysis.isVoiceNote, analysis.durationSec, defaultTimestamp))
                    }
                }
            }
        }

        // 3. Fallback directo a EXTRA_TEXT
        if (results.isEmpty() && fallbackText.isNotBlank()) {
            val analysis = WhatsAppMessageClassifier.analyzeContent(fallbackText)
            results.add(ParsedMessage(title, analysis.mappedText, analysis.isVoiceNote, analysis.durationSec, defaultTimestamp))
        }

        return results
    }

    private fun findQuickReplyAction(notification: Notification): Notification.Action? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val remoteInputs = action.remoteInputs
            if (!remoteInputs.isNullOrEmpty()) {
                for (input in remoteInputs) {
                    if (input.allowFreeFormInput) {
                        return action
                    }
                }
            }
        }
        return null
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn?.let {
            pendingReplyActions.remove(it.key)
            serviceScope.launch {
                try {
                    val db = AdisDatabase.getInstance(applicationContext)
                    db.notificationDao().markKeyDismissed(it.key)
                } catch (e: Exception) {
                    Log.e(TAG, "Error marcando notificación como descartada: ${e.message}")
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (activeInstance == this) activeInstance = null
        _isServiceConnected.value = false
    }
}
