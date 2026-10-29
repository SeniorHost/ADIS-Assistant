package com.example.service

import android.view.accessibility.AccessibilityNodeInfo

enum class CallType { VOICE, VIDEO }

object WhatsAppButtonPicker {
    fun pickButtonIndex(nodes: List<AccessibilityNodeInfo>, type: CallType): Int? {
        // Simple logic to find the best node index
        for (i in nodes.indices) {
            val node = nodes[i]
            val desc = node.contentDescription?.toString()?.lowercase() ?: ""
            val text = node.text?.toString()?.lowercase() ?: ""
            val keywords = if (type == CallType.VOICE) WhatsAppUiIds.voiceDesc else WhatsAppUiIds.videoDesc
            if (keywords.any { desc.contains(it) || text.contains(it) }) return i
        }
        return null
    }
}
