package com.example.service

import android.app.Application
import android.app.Notification
import android.app.Person
import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [26, 28])
class NotificationCompatibilityTest {
    private fun senderFrom(message: Bundle): String {
        val controller = Robolectric.buildService(AdisNotificationListenerService::class.java).create()
        try {
            val notification = Notification().apply {
                extras = Bundle().apply {
                    putParcelableArray(Notification.EXTRA_MESSAGES, arrayOf(message))
                }
            }
            val parser = AdisNotificationListenerService::class.java.getDeclaredMethod(
                "extractMessagesFromNotification", Notification::class.java,
                String::class.java, String::class.java, Long::class.javaPrimitiveType
            ).apply { isAccessible = true }
            val messages = parser.invoke(controller.get(), notification, "Contacto del título", "", 1000L) as List<*>
            assertEquals(1, messages.size)
            val parsed = messages.single()!!
            return parsed.javaClass.getDeclaredMethod("getSender").apply { isAccessible = true }.invoke(parsed) as String
        } finally { controller.destroy() }
    }

    @Test fun missingSenderFallsBackToTitleOnSupportedAndroidVersions() {
        assertEquals("Contacto del título", senderFrom(Bundle().apply { putCharSequence("text", "Hola") }))
    }

    @Test fun legacySenderIsPreserved() {
        assertEquals("Ana", senderFrom(Bundle().apply {
            putCharSequence("text", "Hola")
            putCharSequence("sender", "Ana")
        }))
    }

    @Test @Config(sdk = [28]) fun androidNinePersonIsPreserved() {
        assertEquals("Mamá", senderFrom(Bundle().apply {
            putCharSequence("text", "Hola")
            putParcelable("sender_person", Person.Builder().setName("Mamá").build())
        }))
    }
}
