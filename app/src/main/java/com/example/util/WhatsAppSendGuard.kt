package com.example.util

/** Fail closed when WhatsApp cannot expose an exact recipient and draft. */
object WhatsAppSendGuard {
    fun canSend(expectedContact: String, expectedText: String, actualContact: String?, actualText: String?): Boolean =
        expectedContact.isNotBlank() && expectedText.isNotBlank() &&
            actualContact != null && actualText != null &&
            WakeWordMatcher.normalize(expectedContact).isNotBlank() &&
            WakeWordMatcher.normalize(expectedContact) == WakeWordMatcher.normalize(actualContact) &&
            expectedText == actualText
}
