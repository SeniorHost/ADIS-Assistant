package com.example.commands

import com.example.data.model.ActionType
import com.example.engine.ParsedCallIntent
import com.example.util.WakeWordMatcher

/** Audited, bundled vocabulary. No generated command is executed at runtime. */
data class CommandDefinition(
    val id: String, val category: String, val name: String, val description: String,
    val variants: List<String>, val offline: Boolean, val requirements: Set<String> = emptySet(),
    val implemented: Boolean = true
)

data class UtilityCommand(val id: String, val parameter: String)

object CommandRegistry {
    val transcribeTriggers = listOf(
            "transcribe el audio", "transcribeme el audio", "transcribe audio", "transcribir audio", "transcribir el audio",
            "que dice el audio", "que dijo en el audio", "que dijo el audio", "que dice el audio que mando",
            "que me dijo en el audio", "que me dijo por audio", "que me dejo en el audio", "que me dejo por audio",
            "de que trata el audio", "leeme el audio", "lee el audio", "resumeme el audio", "resume el audio",
            "que hay en el audio", "que mando en el audio"
        )
    val playTriggers = listOf(
            "reproduce el audio", "reproduce audio", "reproducir el audio", "reproducir audio", "reproduceme el audio",
            "pon el audio", "ponme el audio", "ponme el audio que mando", "pon el ultimo audio", "pon los audios",
            "escucha el audio", "escuchemos el audio", "escuchar el audio",
            "play al audio", "dale play al audio", "dale al audio", "dale play",
            "reproduce el audio pendiente", "tengo audios", "hay audios", "pon los audios sin escuchar"
        )
    val openChatTriggers = listOf(
            "abre el chat", "abreme el chat", "abrir el chat", "abre chat", "abrir chat",
            "abre el whatsapp", "abreme el whatsapp", "abre whatsapp", "abrir whatsapp",
            "muestrame el chat", "muestra el chat", "mostrar chat", "muestrame el whatsapp",
            "ve al chat", "vete al chat", "ir al chat", "vamos al chat",
            "abreme lo que mando", "abre lo que mando", "abre el mensaje", "abreme el mensaje"
        )
    val readSpecificTriggers = listOf(
            "leeme el mensaje", "lee el mensaje", "leeme los mensajes", "lee los mensajes",
            "lee lo que me escribio", "leeme lo que me escribio", "lee lo que mando", "leeme lo que mando",
            "que me escribio", "que me mando", "que me puso", "que quiere",
            "dime que dijo", "cuentame que me puso", "cuentame que dijo", "revisa el mensaje",
            "revisame el mensaje", "que dice"
        )
    val generalReadTriggers = listOf(
            "que mensajes tengo", "tengo mensajes", "tengo algo pendiente", "que me llego",
            "quien me escribio", "leeme lo pendiente", "leeme los chats sin responder",
            "revisa mis mensajes", "lee mis mensajes", "leer mensajes", "revisar mensajes",
            "mis mensajes", "mensajes pendientes", "chats pendientes", "chats sin responder",
            "tengo notificaciones", "leeme las notificaciones"
        )

    val callVariants = listOf("Llama a {contacto}", "Marca a {contacto}", "Quiero llamar a {contacto}", "Haz una llamada a {contacto}", "Comunícame con {contacto}", "Telefonea a {contacto}")
    val categories = listOf("Llamadas", "Mensajes", "Alarmas", "Notas", "Aplicaciones", "Sistema", "Multimedia")
    val commands = listOf(
        CommandDefinition("greeting", "Sistema", "Saludar y ayuda", "Respuestas locales y ayuda de ADIS.", listOf("Hola", "Qué puedes hacer", "Ayuda", "Quién eres", "Cómo estás", "Gracias"), true),
        CommandDefinition("joke", "Sistema", "Contar un chiste", "Selecciona un chiste del catálogo local.", listOf("Cuéntame un chiste", "Dime un chiste", "Otro chiste"), true),
        CommandDefinition("math", "Sistema", "Cálculo básico", "Operaciones numéricas básicas; no interpreta expresiones arbitrarias.", listOf("Cuánto es 2 más 3", "Cuánto es 8 entre 2"), true),
        CommandDefinition("nickname", "Sistema", "Nombre del usuario", "Guarda el nombre preferido en el perfil local.", listOf("Llámame {contacto}", "Mi nombre es {contacto}"), true),
        CommandDefinition("call", "Llamadas", "Llamar a un contacto", "Busca el contacto y realiza la llamada; puede abrir el marcador si falta permiso.", callVariants, true, setOf("Contactos", "Teléfono")),
        CommandDefinition("whatsapp_call", "Llamadas", "Llamada WhatsApp", "Inicia una llamada mediante WhatsApp.", listOf("Llama a {contacto} por WhatsApp", "Haz una llamada de WhatsApp a {contacto}"), false, setOf("Contactos", "WhatsApp", "Accesibilidad")),
        CommandDefinition("video_call", "Llamadas", "Videollamada", "Inicia una videollamada de WhatsApp.", listOf("Videollama a {contacto}", "Haz una videollamada a {contacto}", "Llama por video a {contacto}"), false, setOf("Contactos", "WhatsApp", "Accesibilidad")),
        CommandDefinition("send", "Mensajes", "Enviar mensaje WhatsApp", "Verifica contacto y texto antes del envío. WhatsApp requiere conexión para entregarlo.", listOf("Manda un mensaje a {contacto} diciendo {texto}", "Envíale a {contacto} con el texto {texto}", "Escríbele a {contacto} y dile que {texto}"), false, setOf("Contactos", "WhatsApp", "Accesibilidad")),
        CommandDefinition("read", "Mensajes", "Leer mensajes recibidos", "Lee las notificaciones ya capturadas en este teléfono.", listOf("Lee los mensajes de {contacto}", "Qué me escribió {contacto}", "Tengo mensajes"), true, setOf("Acceso a notificaciones")),
        CommandDefinition("reply", "Mensajes", "Responder mensaje", "Responde al destinatario mediante las acciones de WhatsApp disponibles.", listOf("Responde a {contacto} que {texto}", "Contéstale a {contacto} que {texto}"), false, setOf("Acceso a notificaciones", "WhatsApp")),
        CommandDefinition("chat", "Mensajes", "Abrir chat", "Abre una conversación del contacto.", listOf("Abre el chat de {contacto}", "Muéstrame el chat de {contacto}", "Ve al chat de {contacto}"), true, setOf("Contactos", "WhatsApp")),
        CommandDefinition("alarm", "Alarmas", "Preparar alarma", "Prepara hora y minutos en Reloj. Confirma la creación y, si corresponde, la fecha de mañana en esa aplicación.", listOf("Pon una alarma a las {hora}", "Despiértame a las {hora}", "Programa una alarma para mañana"), true, setOf("Reloj compatible")),
        CommandDefinition("timer", "Alarmas", "Temporizador", "Todavía no tiene una ruta local de ejecución.", listOf("Pon un temporizador de {minutos} minutos"), true, implemented = false),
        CommandDefinition("remember", "Notas", "Guardar una nota", "Guarda texto en la memoria local de ADIS; no programa una notificación.", listOf("Recuerda que {texto}", "Guarda que {texto}", "Anota que {texto}"), true),
        CommandDefinition("recall", "Notas", "Consultar memoria", "Lee la última nota guardada, sin buscar por tema.", listOf("Qué recuerdas de {tema}", "Qué te dije de {tema}", "Qué sabes de {tema}"), true),
        CommandDefinition("reminder", "Notas", "Recordatorio con aviso", "El almacenamiento actual no incluye un planificador de avisos fiable.", listOf("Recuérdame {texto}"), true, implemented = false),
        CommandDefinition("open_app", "Aplicaciones", "Abrir una aplicación", "Abre una aplicación visible cuyo nombre coincida exactamente y sin ambigüedad.", listOf("Abre {aplicación}", "Inicia {aplicación}", "Abre la aplicación {aplicación}"), true, setOf("Aplicación instalada y visible")),
        CommandDefinition("time", "Sistema", "Hora", "Consulta el reloj del teléfono.", listOf("Qué hora es", "Dime la hora", "Hora actual"), true),
        CommandDefinition("date", "Sistema", "Fecha", "Consulta la fecha del teléfono.", listOf("Qué día es hoy", "Fecha de hoy", "Qué fecha es"), true),
        CommandDefinition("flashlight", "Sistema", "Linterna", "Comprueba el estado que comunica Android. Necesita flash libre y permiso de cámara.", listOf("Enciende la linterna", "Apaga la linterna"), true, setOf("Cámara")),
        CommandDefinition("settings", "Sistema", "Wi-Fi, Bluetooth y brillo", "No hay rutas locales implementadas para modificar estos ajustes.", listOf("Activa el Wi-Fi", "Activa Bluetooth", "Sube el brillo"), true, implemented = false),
        CommandDefinition("play_audio", "Multimedia", "Reproducir audio WhatsApp", "Reproduce una nota de voz existente en WhatsApp.", listOf("Reproduce el audio de {contacto}", "Pon el audio de {contacto}", "Dale play al audio de {contacto}"), true, setOf("WhatsApp", "Accesibilidad")),
        CommandDefinition("transcribe", "Multimedia", "Transcribir audio WhatsApp", "Envía el archivo de audio a Gemini para transcribirlo; requiere conexión y una clave válida.", listOf("Transcribe el audio de {contacto}", "Qué dice el audio que mandó {contacto}", "Resúmeme el audio de {contacto}"), false, setOf("Carpeta de audios", "Clave Gemini")),
        CommandDefinition("volume", "Sistema", "Volumen multimedia", "Modifica y comprueba el volumen multimedia, sujeto a las restricciones de Android.", listOf("Sube el volumen", "Baja el volumen"), true),
        CommandDefinition("hangup", "Llamadas", "Finalizar llamada", "Solicita finalizar una llamada telefónica; necesita permiso y autorización efectiva de Android. No termina llamadas de WhatsApp.", listOf("Corta la llamada", "Cuelga la llamada"), true, setOf("Finalizar llamadas")),
        CommandDefinition("sms", "Mensajes", "Preparar SMS", "Abre Mensajes con el contacto y texto opcional. El usuario revisa y confirma; el envío depende del servicio móvil.", listOf("Manda un SMS a {contacto}", "Envía un mensaje de texto a {contacto}"), true, setOf("Contactos", "Mensajes compatible")),
        CommandDefinition("music", "Multimedia", "Control de música", "Todavía no tiene integración con un reproductor.", listOf("Pausa la música", "Siguiente canción"), true, implemented = false)
    )

    fun status(command: CommandDefinition, ready: Set<String>): String = when {
        !command.implemented -> "No implementado"
        !ready.containsAll(command.requirements) -> "Requiere configuración"
        else -> "Disponible"
    }

    fun isUnsafeCompound(text: String): Boolean = Regex("\\b(?:no|nunca|tampoco|si|cuando|quizas|tal vez)\\b|\\s(?:y|o|luego|despues)\\s", RegexOption.IGNORE_CASE)
        .containsMatchIn(WakeWordMatcher.normalize(text))

    private val polite = "(?:(?:por favor|puedes|podr[ií]as|quiero|quisiera|necesito)\\s+)?"
    private val verb = "(?:llama(?:r|le|n)?|ll[aá]male|marca(?:r|le)?|m[aá]rcale|telefonea(?:r)?|comun[ií]came|videollama(?:r)?|(?:haz|hazle|hazme|haceme)\\s+una\\s+(?:llamada|videollamada))"
    private val platform = "(?:whatsapp|wasap|wassap|guasap|guatsap|watsap|wa|video)"
    private val callPattern = Regex("^${polite}($verb)(?=\\s|$)(?:\\s+(?:por|de)\\s+($platform))?(?:\\s+(?:a|con)\\s+|\\s+)?(.*?)(?:\\s+por\\s+($platform))?$", RegexOption.IGNORE_CASE)

    fun parseCall(raw: String): ParsedCallIntent? {
        val text = raw.trim().trimEnd('.', '!')
        if (isUnsafeCompound(text) || text.contains('?') || text.contains('¿')) return null
        val match = callPattern.matchEntire(text) ?: return null
        val contact = match.groupValues[3].trim().takeIf { it.isNotEmpty() }
        val normalized = WakeWordMatcher.normalize(text)
        if (contact != null && Regex("\\b(?:llama|marca|envia|manda|abre|mensaje|diciendo)\\b").containsMatchIn(WakeWordMatcher.normalize(contact))) return null
        val action = when {
            WakeWordMatcher.normalize(match.groupValues[1]).contains("video") || WakeWordMatcher.normalize(match.groupValues[2]) == "video" || WakeWordMatcher.normalize(match.groupValues[4]) == "video" -> ActionType.VIDEOLLAMAR
            match.groupValues[2].isNotBlank() || match.groupValues[4].isNotBlank() -> ActionType.LLAMADA_WHATSAPP
            else -> ActionType.LLAMADA_NORMAL
        }
        return ParsedCallIntent(action, contact)
    }

    fun utility(raw: String): UtilityCommand? {
        val rules = listOf(
            "nickname" to "(?:ll[aá]mame|mi nombre es) (.+)",
            "remember" to "(?:recuerda|guarda|anota) que (.+)",
            "recall" to "(?:qu[eé] recuerdas de|qu[eé] te dije de|qu[eé] sabes de) (.+)",
            "open_app" to "(?:abre(?: la aplicaci[oó]n)?|inicia) (.+)"
        )
        return rules.mapNotNull { (id, pattern) -> Regex(pattern, RegexOption.IGNORE_CASE).matchEntire(raw.trim())?.let { UtilityCommand(id, it.groupValues[1].trim()) } }.singleOrNull()
    }
}
