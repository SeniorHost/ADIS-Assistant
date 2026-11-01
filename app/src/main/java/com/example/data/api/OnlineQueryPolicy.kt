package com.example.data.api

import com.example.util.WakeWordMatcher

object OnlineQueryPolicy {
    fun needsFreshSources(query: String): Boolean = Regex(
        "\\b(?:ultimo|ultima|ultimos|ultimas|reciente|recientes|hoy|ayer|ahora|actual|actuales|actualizado|noticias|clima|pronostico|cotizacion|precio|presidente|terremoto|sismo|alerta|202[6-9]|203[0-9])\\b"
    ).containsMatchIn(WakeWordMatcher.normalize(query))

    fun routeOnlineFirst(query: String): Boolean {
        val text = WakeWordMatcher.normalize(query)
        val question = Regex("^(?:que|cual|cuando|donde|como|quien|cuanto|hay|hubo|noticias|ultimo|ultima|clima|precio|cotizacion)\\b").containsMatchIn(text)
        val localMessages = Regex("\\b(?:mensaje|mensajes|audio|audios|escribio|mando|notificaciones)\\b").containsMatchIn(text)
        return question && !localMessages && needsFreshSources(query)
    }

    fun spokenAnswer(answer: String): String = if (answer.contains("\n\nFuentes:\n")) {
        answer.substringBefore("\n\nFuentes:\n") + " Puedes consultar las fuentes en pantalla."
    } else answer

    fun httpError(code: Int): String = when (code) {
        400 -> "El proveedor no admite esta solicitud o la búsqueda para el modelo configurado (HTTP 400)."
        401, 403 -> "La clave API fue rechazada o no tiene permisos (HTTP $code). Revisa Ajustes."
        404 -> "El modelo solicitado no está disponible (HTTP 404)."
        429 -> "La cuota del proveedor está agotada (HTTP 429)."
        in 500..599 -> "El proveedor está temporalmente indisponible (HTTP $code)."
        else -> "La consulta falló en el proveedor (HTTP $code)."
    }
    const val UNVERIFIED = "No pude verificar información reciente con fuentes actualizadas. No puedo confirmar fechas ni resultados. Consulta una fuente oficial, como el Centro Sismológico Nacional de Chile: https://www.sismologia.cl/"
}
