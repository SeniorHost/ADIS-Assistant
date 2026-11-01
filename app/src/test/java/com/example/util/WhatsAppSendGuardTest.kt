package com.example.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppSendGuardTest {
    @Test fun exactRecipientAndDraft() {
        assertTrue(WhatsAppSendGuard.canSend("Mamá", "Llego a las 8", "mamá", "Llego a las 8"))
    }
    @Test fun rejectsPartialRecipient() {
        assertFalse(WhatsAppSendGuard.canSend("Ana", "Hola", "Ana María", "Hola"))
    }
    @Test fun rejectsDifferentTextIncludingPunctuation() {
        assertFalse(WhatsAppSendGuard.canSend("Ana", "No, voy", "Ana", "No voy"))
    }
    @Test fun rejectsMissingTitleOrDraft() {
        assertFalse(WhatsAppSendGuard.canSend("Ana", "Hola", null, "Hola"))
        assertFalse(WhatsAppSendGuard.canSend("Ana", "Hola", "Ana", null))
    }
    @Test fun rejectsBlankExpectations() {
        assertFalse(WhatsAppSendGuard.canSend("", "Hola", "", "Hola"))
        assertFalse(WhatsAppSendGuard.canSend("Ana", "", "Ana", ""))
    }
    @Test fun preservesExactDraftIncludingWhitespace() {
        assertFalse(WhatsAppSendGuard.canSend("Ana", "Hola", "Ana", "Hola "))
    }
}
