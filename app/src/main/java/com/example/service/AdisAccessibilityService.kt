package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.util.WakeWordMatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AdisAccessibilityService : AccessibilityService() {

    enum class PendingCallType { NONE, VOICE, VIDEO }

    private enum class CallStage { IDLE, WAIT_CHAT, WAIT_CONFIRM }

    companion object {
        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

        @Volatile private var instance: AdisAccessibilityService? = null

        private data class PendingSend(val contact: String, val text: String)
        @Volatile private var expectedSend: PendingSend? = null
        @Volatile private var pendingAutoSend = false
        @Volatile private var autoSendTimestamp = 0L

        @Volatile private var pendingCallType = PendingCallType.NONE
        @Volatile private var pendingCallContactName: String? = null
        @Volatile private var callTimestamp = 0L
        @Volatile private var callStage = CallStage.IDLE
        @Volatile private var confirmDeadline = 0L

        // Reproducción de notas de voz
        @Volatile private var pendingAudioPlay = false
        @Volatile private var audioPlayContactName: String? = null
        @Volatile private var audioPlayTimestamp = 0L
        @Volatile private var audioPlayingActive = false
        @Volatile private var audioPlayDeadline = 0L
        @Volatile private var lastKnownAudioDurationSec = 0

        var onMessageAutoSent: (() -> Unit)? = null
        var onCallAutoStarted: ((String) -> Unit)? = null
        var onCallAutoFailed: ((String) -> Unit)? = null
        var onAudioPlayStarted: (() -> Unit)? = null
        var onAudioPlayFinished: (() -> Unit)? = null
        var onAudioPlayFailed: ((String) -> Unit)? = null

        fun triggerPendingAudioPlay(contactName: String?, durationSec: Int = 0) {
            pendingAudioPlay = true
            audioPlayContactName = contactName
            audioPlayTimestamp = System.currentTimeMillis()
            audioPlayingActive = false
            lastKnownAudioDurationSec = durationSec
            instance?.ensurePolling()
        }

        fun cancelPendingAudioPlay() {
            pendingAudioPlay = false
            audioPlayContactName = null
            audioPlayingActive = false
        }

        fun cancelPendingAutoSend() {
            pendingAutoSend = false
            expectedSend = null
        }

        fun triggerPendingAutoSend(contact: String, text: String) {
            expectedSend = PendingSend(contact, text)
            pendingAutoSend = true
            autoSendTimestamp = System.currentTimeMillis()
            instance?.ensurePolling()
        }

        /** Se abrió el chat del contacto: hay que pulsar el ícono de llamada y luego confirmar. */
        fun triggerPendingCall(type: PendingCallType, contactName: String) {
            pendingCallType = type
            pendingCallContactName = contactName
            callTimestamp = System.currentTimeMillis()
            callStage = CallStage.WAIT_CHAT
            instance?.ensurePolling()
        }

        /** WhatsApp ya recibió la orden de llamar por el contacto: solo hay que pulsar la confirmación si aparece. */
        fun expectCallConfirmation(type: PendingCallType, contactName: String) {
            pendingCallType = type
            pendingCallContactName = contactName
            callTimestamp = System.currentTimeMillis()
            callStage = CallStage.WAIT_CONFIRM
            confirmDeadline = callTimestamp + 6000L
            instance?.ensurePolling()
        }

        fun cancelPendingCall() {
            pendingCallType = PendingCallType.NONE
            pendingCallContactName = null
            callStage = CallStage.IDLE
        }

        fun isAccessibilityEnabled(context: Context): Boolean {
            val expectedServiceName = "${context.packageName}/${AdisAccessibilityService::class.java.canonicalName}"
            val enabledServicesSetting = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val colonSplitter = TextUtils.SimpleStringSplitter(':')
            colonSplitter.setString(enabledServicesSetting)
            while (colonSplitter.hasNext()) {
                if (colonSplitter.next().equals(expectedServiceName, ignoreCase = true)) return true
            }
            return false
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var polling = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            try { processWindow() } catch (_: Exception) { }
            if (pendingAutoSend || pendingCallType != PendingCallType.NONE || pendingAudioPlay) {
                mainHandler.postDelayed(this, 400L)
            } else {
                polling = false
            }
        }
    }

    fun ensurePolling() {
        mainHandler.post {
            if (!polling) {
                polling = true
                mainHandler.post(pollRunnable)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isServiceConnected.value = true
    }

    override fun onDestroy() {
        cancelPendingAutoSend()
        instance = null
        _isServiceConnected.value = false
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onInterrupt() {
        _isServiceConnected.value = false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try { processWindow() } catch (_: Exception) { }
    }

    // ---------- Lógica principal ----------
    private fun processWindow() {
        val now = System.currentTimeMillis()
        if (pendingAutoSend && now - autoSendTimestamp > 8000L) cancelPendingAutoSend()
        if (pendingAudioPlay && !audioPlayingActive && now - audioPlayTimestamp > 10000L) {
            failAudioPlay("No pude reproducirlo")
            return
        }
        if (!pendingAutoSend && pendingCallType == PendingCallType.NONE && !pendingAudioPlay) return

        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: ""
        if (pkg !in setOf("com.whatsapp", "com.whatsapp.w4b")) {
            if (pendingCallType != PendingCallType.NONE && callStage == CallStage.WAIT_CHAT && now - callTimestamp > 12000L) {
                failCall("Timeout: no se pudo iniciar la llamada")
            }
            if (pendingAudioPlay && !audioPlayingActive && now - audioPlayTimestamp > 10000L) {
                failAudioPlay("No pude reproducirlo")
            }
            return
        }

        if (pendingAutoSend) findAndClickSendButton(root)
        if (pendingCallType != PendingCallType.NONE) handleCall(root, now)
        if (pendingAudioPlay) handleAudioPlay(root, now)
    }

    private var audioScrollAttempts = 0

    private fun handleAudioPlay(root: AccessibilityNodeInfo, now: Long) {
        val contact = audioPlayContactName
        if (!contact.isNullOrBlank()) {
            val titleOk = chatTitleMatches(root, contact)
            if (titleOk == false && now - audioPlayTimestamp < 3000L) return
        }

        if (audioPlayingActive) {
            val isStillPlaying = checkIfAudioIsPlaying(root)
            if (!isStillPlaying || now > audioPlayDeadline) {
                finishAudioPlay()
            }
            return
        }

        val clicked = findAndClickLowestPlayButton(root)
        if (clicked) {
            audioPlayingActive = true
            audioScrollAttempts = 0
            val duration = if (lastKnownAudioDurationSec > 0) lastKnownAudioDurationSec else 15
            audioPlayDeadline = now + (duration * 1000L) + 3500L
            mainHandler.post { onAudioPlayStarted?.invoke() }
        } else {
            if (audioScrollAttempts < 4) {
                audioScrollAttempts++
                scrollForwardIfPossible(root)
            } else {
                failAudioPlay("No encontré el audio")
            }
        }
    }

    private fun finishAudioPlay() {
        pendingAudioPlay = false
        audioPlayingActive = false
        audioPlayContactName = null
        audioScrollAttempts = 0
        mainHandler.post { onAudioPlayFinished?.invoke() }
    }

    private fun failAudioPlay(message: String) {
        pendingAudioPlay = false
        audioPlayingActive = false
        audioPlayContactName = null
        audioScrollAttempts = 0
        mainHandler.post { onAudioPlayFailed?.invoke(message) }
    }

    private fun checkIfAudioIsPlaying(root: AccessibilityNodeInfo): Boolean {
        val nodes = collectNodes(root, 300) { n ->
            val text = textOf(n)
            text.contains("pausar") || text.contains("pause") || text.contains("detener")
        }
        return nodes.isNotEmpty()
    }

    private fun scrollForwardIfPossible(root: AccessibilityNodeInfo) {
        val scrollable = collectNodes(root, 100) { it.isScrollable }
        scrollable.lastOrNull()?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    private fun isInBottomRegion(node: AccessibilityNodeInfo): Boolean {
        val r = Rect()
        node.getBoundsInScreen(r)
        val h = resources.displayMetrics.heightPixels
        return r.bottom >= (h * 0.88f).toInt()
    }

    private fun findAndClickLowestPlayButton(root: AccessibilityNodeInfo): Boolean {
        val foundNodes = mutableListOf<AccessibilityNodeInfo>()
        for (id in WhatsAppUiIds.voiceNotePlayButtonIds) {
            val list = root.findAccessibilityNodeInfosByViewId(id)
            if (list.isNotEmpty()) {
                foundNodes.addAll(list)
            }
        }

        if (foundNodes.isEmpty()) {
            val playKeywords = listOf(
                "reproducir", "play", "mensaje de voz", "nota de voz", "voice message", "reproducir mensaje de voz", "reproducir audio"
            )
            val candidates = collectNodes(root, 400) { n ->
                val s = textOf(n)
                if (s.contains("pausa") || s.contains("pause") || s.contains("detener")) return@collectNodes false
                if (isInBottomRegion(n) && (s.contains("grabar") || s.contains("record") || s.contains("microfono") || s.contains("mensaje de voz"))) {
                    return@collectNodes false
                }
                playKeywords.any { kw -> s.contains(kw) }
            }
            foundNodes.addAll(candidates)
        }

        val validNodes = foundNodes.filter { n ->
            val s = textOf(n)
            !(s.contains("pausa") || s.contains("pause") || s.contains("detener")) &&
            !(isInBottomRegion(n) && (s.contains("grabar") || s.contains("record") || s.contains("microfono")))
        }

        if (validNodes.isEmpty()) return false

        var lowestNode: AccessibilityNodeInfo? = null
        var lowestY = -1
        val rect = Rect()

        for (node in validNodes) {
            node.getBoundsInScreen(rect)
            if (rect.bottom > lowestY) {
                lowestY = rect.bottom
                lowestNode = node
            }
        }

        return lowestNode?.let { performClickOnNode(it) } ?: false
    }

    private fun handleCall(root: AccessibilityNodeInfo, now: Long) {
        val type = pendingCallType
        val name = pendingCallContactName ?: ""

        when (callStage) {
            CallStage.WAIT_CHAT -> {
                if (now - callTimestamp > 12000L) {
                    failCall("Timeout: no se pudo iniciar la llamada")
                    return
                }
                val titleOk = chatTitleMatches(root, name)
                // Nunca llamar si el chat visible no coincide o no puede verificarse.
                if (titleOk != true) return
                if (clickCallIcon(root, type)) {
                    callStage = CallStage.WAIT_CONFIRM
                    confirmDeadline = now + 5000L
                }
            }
            CallStage.WAIT_CONFIRM -> {
                if (clickCallConfirmation(root)) {
                    finishCall(name)
                    return
                }
                if (isCallScreen(root)) {
                    finishCall(name)
                } else if (now > confirmDeadline) {
                    failCall("No pude confirmar que la llamada comenzara")
                }
            }
            CallStage.IDLE -> { }
        }
    }

    private fun finishCall(name: String) {
        cancelPendingCall()
        mainHandler.post { onCallAutoStarted?.invoke(name) }
    }

    private fun failCall(message: String) {
        cancelPendingCall()
        mainHandler.post { onCallAutoFailed?.invoke(message) }
    }

    // ---------- Búsqueda de nodos ----------
    private fun collectNodes(
        root: AccessibilityNodeInfo,
        maxNodes: Int = 400,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        stack.add(root to 0)
        var visited = 0
        while (stack.isNotEmpty() && visited < maxNodes) {
            val (node, depth) = stack.removeLast()
            visited++
            if (predicate(node)) out.add(node)
            if (depth < 30) {
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { stack.add(it to depth + 1) }
                }
            }
        }
        return out
    }

    private fun isInTopRegion(node: AccessibilityNodeInfo): Boolean {
        val r = Rect()
        node.getBoundsInScreen(r)
        val h = resources.displayMetrics.heightPixels
        return r.top in 0..(h * 0.22f).toInt()
    }

    private fun textOf(node: AccessibilityNodeInfo): String =
        WakeWordMatcher.normalize("${node.text ?: ""} ${node.contentDescription ?: ""}")

    private fun matchesCallIcon(node: AccessibilityNodeInfo, type: PendingCallType): Boolean {
        val s = textOf(node)
        if (s.isEmpty() || s == "llamadas" || s == "calls") return false
        return if (type == PendingCallType.VIDEO) {
            s.contains("videollamada") || s.contains("video llamada") ||
                s.contains("llamada de video") || s.contains("video call")
        } else {
            s.contains("llamada de voz") || s.contains("voice call") || s.contains("audio call") ||
                s == "llamada" || s == "llamar" || s == "call"
        }
    }

    private fun clickCallIcon(root: AccessibilityNodeInfo, type: PendingCallType): Boolean {
        val ids = if (type == PendingCallType.VOICE) WhatsAppUiIds.voiceCallIds else WhatsAppUiIds.videoCallIds
        for (id in ids) {
            for (n in root.findAccessibilityNodeInfosByViewId(id)) {
                if (performClickOnNode(n)) return true
            }
        }
        val candidates = collectNodes(root) { n -> isInTopRegion(n) && matchesCallIcon(n, type) }
        for (n in candidates) {
            if (performClickOnNode(n)) return true
        }
        return false
    }

    private val positiveLabels = setOf(
        "llamar", "videollamada", "video llamada", "iniciar videollamada", "iniciar llamada",
        "llamada", "call", "video call", "start call", "start video call"
    )

    private fun clickCallConfirmation(root: AccessibilityNodeInfo): Boolean {
        val buttons = collectNodes(root) { n ->
            val t = WakeWordMatcher.normalize(n.text?.toString() ?: "")
            t in positiveLabels &&
                (n.isClickable || n.className?.toString()?.contains("Button") == true)
        }
        for (b in buttons) {
            if (performClickOnNode(b)) return true
        }
        return false
    }

    private fun isCallScreen(root: AccessibilityNodeInfo): Boolean {
        val hits = collectNodes(root, 250) { n ->
            val s = textOf(n)
            s.isNotEmpty() && WhatsAppUiIds.callScreenMarkers.any { m -> s.contains(m) }
        }
        return hits.isNotEmpty()
    }

    /** true = coincide, false = es otro chat, null = no se pudo determinar. */
    private fun chatTitleMatches(root: AccessibilityNodeInfo, target: String): Boolean? {
        if (target.isBlank()) return null
        for (id in WhatsAppUiIds.contactNameIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            if (nodes.isNotEmpty()) return isMatch(nodes.first().text?.toString() ?: "", target)
        }
        return null
    }

    private fun isMatch(text: String, targetName: String): Boolean {
        val normText = WakeWordMatcher.normalize(text)
        val normTarget = WakeWordMatcher.normalize(targetName)
        val targetWords = normTarget.split(" ").filter { it.length >= 3 }
        return targetWords.all { normText.contains(it) }
    }

    // ---------- Envío automático de mensajes (sin cambios de comportamiento) ----------
    private fun findAndClickSendButton(node: AccessibilityNodeInfo): Boolean {
        val expected = expectedSend ?: return false
        val pkg = node.packageName?.toString() ?: return false
        val title = node.findAccessibilityNodeInfosByViewId("$pkg:id/conversation_contact_name").singleOrNull()?.text?.toString()
        val draft = node.findAccessibilityNodeInfosByViewId("$pkg:id/entry").singleOrNull()?.text?.toString()
        if (!com.example.util.WhatsAppSendGuard.canSend(expected.contact, expected.text, title, draft)) return false
        val sendById = node.findAccessibilityNodeInfosByViewId("$pkg:id/send")
        for (btn in sendById) {
            if (performClickOnNode(btn)) {
                onAutoSendSuccess()
                return true
            }
        }
        if (recursiveSearchContentDescription(node)) {
            onAutoSendSuccess()
            return true
        }
        return false
    }

    private fun recursiveSearchContentDescription(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        if (desc == "enviar" || desc == "send" || desc.contains("enviar mensaje") || desc.contains("send message")) {
            return performClickOnNode(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null && recursiveSearchContentDescription(child)) return true
        }
        return false
    }

    private fun performClickOnNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            current = current.parent
        }
        return false
    }

    private fun onAutoSendSuccess() {
        cancelPendingAutoSend()
        mainHandler.post { onMessageAutoSent?.invoke() }
    }
}
