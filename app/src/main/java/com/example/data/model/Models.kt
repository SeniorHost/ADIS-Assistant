package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Representa los diferentes estados visuales y operativos de la asistente Adis.
 */
enum class AssistantState {
    IDLE,       // Inactiva / En espera
    LISTENING,  // Escuchando al usuario (micrófono activo)
    THINKING,   // Procesando con Gemini
    SPEAKING    // Hablando respuesta por TTS
}

/**
 * Clasificación de tipo según el modelo Gemini
 */
enum class IntentType {
    COMANDO,
    PREGUNTA,
    SOLO_ACTIVACION
}

/**
 * Acciones soportadas por Adis
 */
enum class ActionType {
    ENVIAR_MENSAJE,
    LLAMADA_NORMAL,
    LLAMADA_WHATSAPP,
    VIDEOLLAMAR,
    LEER_MENSAJES,
    RESPONDER_MENSAJE,
    ABRIR_CHAT,
    REPRODUCIR_AUDIO,
    TRANSCRIBIR_AUDIO,
    ABRIR_APP,
    LINTERNA,
    WIFI,
    BLUETOOTH,
    VOLUMEN,
    BRILLO,
    NO_MOLESTAR,
    BATERIA,
    ALARMA,
    TEMPORIZADOR,
    NAVEGAR,
    MUSICA,
    BUSCAR_WEB,
    SMS,
    CORREO,
    NINGUNA
}

/**
 * Respuesta estructurada devuelta por el cerebro Gemini o enrutador local
 */
data class AdisIntentResult(
    val tipo: IntentType,
    val accion: ActionType,
    val contacto: String? = null,
    val mensaje: String? = null,
    val respuesta: String,
    val confidence: Float = 1.0f
)

/**
 * Mensaje individual del historial de conversación
 */
@Entity(tableName = "chat_messages")
data class ChatMessage(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val sender: String, // "user" o "adis"
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val actionType: String? = null,
    val isError: Boolean = false
)

/**
 * Registro de acciones realizadas para el Dashboard
 */
@Entity(tableName = "action_logs")
data class ActionLog(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val action: String,
    val detail: String,
    val timestamp: Long = System.currentTimeMillis(),
    val success: Boolean = true
)

/**
 * Notificación capturada de WhatsApp por NotificationListenerService
 */
@Entity(tableName = "whatsapp_notifications")
data class WhatsAppNotificationItem(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val sender: String,
    val messageText: String,
    val timestamp: Long = System.currentTimeMillis(),
    val notificationKey: String = "",
    val canReply: Boolean = false,
    val isPending: Boolean = true,
    val isVoiceNote: Boolean = false,
    val durationSec: Int = 0
)

/**
 * Ajustes y preferencias del usuario
 */
@Entity(tableName = "user_settings")
data class UserSettings(
    @PrimaryKey val id: Int = 1,
    val confirmBeforeSending: Boolean = false,
    val customApiKey: String = "",
    val voiceSpeed: Float = 1.0f,
    val wakeWordEnabled: Boolean = false,
    val saveHistory: Boolean = true
)

@Entity(tableName = "user_profile")
data class UserProfile(
    @PrimaryKey val id: Int = 1,
    val userName: String = "Usuario",
    val nickname: String = "Javi",
    val city: String = "Santiago de Chile",
    val tone: String = "casual"
)

@Entity(tableName = "memories")
data class Memory(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val key: String,
    val value: String,
    val category: String = "general",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "reminders")
data class Reminder(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val text: String,
    val dateTime: Long,
    val repeat: String = "none",
    val done: Boolean = false
)

@Entity(tableName = "contact_aliases")
data class ContactAlias(
    @PrimaryKey val alias: String,
    val realName: String
)
