package com.example.local

import com.example.commands.CommandRegistry
import com.example.data.model.ActionType
import com.example.util.WakeWordMatcher
import kotlinx.coroutines.sync.withLock

enum class LocalAction { OPEN_APP, CALL, END_CALL, ALARM, TORCH, VOLUME, SMS }
data class LocalCommand(
    val action: LocalAction, val parameter: String = "", val text: String? = null,
    val hour: Int? = null, val minute: Int = 0, val tomorrow: Boolean = false, val enabled: Boolean = false
)
sealed interface LocalResolution {
    data class Execute(val command: LocalCommand) : LocalResolution
    data class Clarify(val message: String, val alarmTomorrow: Boolean? = null) : LocalResolution
    data object NotLocal : LocalResolution
}

/** This layer has no Android or provider dependency and never executes partial/fuzzy matches. */
object LocalCommandResolver {
    fun resolve(input: String): LocalResolution {
        val raw = input.trim().trimEnd('.', '!', '?').replace(Regex("^(?:oye|hola|hey)\\s+adis[,!]?\\s+", RegexOption.IGNORE_CASE), "")
        val norm = WakeWordMatcher.normalize(raw)
        val localVerb = "(?:abre|abrir|inicia|iniciar|llama|llamar|marca|marcar|haz|quiero llamar|enciende|apaga|sube|baja|pon|programa|despiertame|corta|cuelga|finaliza|manda|envia)"
        if (Regex("^(?:no|nunca|si|cuando)\\s+.*\\b$localVerb\\b").containsMatchIn(norm))
            return LocalResolution.Clarify("La orden es condicional o negada. Dime una sola acción explícita.")
        if (Regex("^(?:por favor )?$localVerb\\b").containsMatchIn(norm) &&
            Regex("\\b(?:y|o|luego|despues)\\s+$localVerb\\b").containsMatchIn(norm))
            return LocalResolution.Clarify("Hay varias acciones posibles. Dime una sola orden.")
        if (norm in setOf("corta la llamada", "cuelga", "cuelga la llamada", "finaliza la llamada", "termina la llamada"))
            return LocalResolution.Execute(LocalCommand(LocalAction.END_CALL))
        if (norm in setOf("enciende la linterna", "enciende linterna", "activa la linterna", "apaga la linterna", "apaga linterna", "desactiva la linterna"))
            return LocalResolution.Execute(LocalCommand(LocalAction.TORCH, enabled = norm.startsWith("enciende") || norm.startsWith("activa")))
        if (norm in setOf("sube el volumen", "sube volumen", "aumenta el volumen", "baja el volumen", "baja volumen", "reduce el volumen"))
            return LocalResolution.Execute(LocalCommand(LocalAction.VOLUME, enabled = norm.startsWith("sube") || norm.startsWith("aumenta")))
        if (Regex("^(?:pon|crea|programa|configura|despiertame)\\b").containsMatchIn(norm) && (norm.contains("alarma") || norm.startsWith("despiertame")))
            return alarm(raw, norm.replace("de la manana", "").contains("manana"))
        val sms = Regex("^(?:manda|m[aá]nda|env[ií]a|env[ií]ale)\\s+(?:(?:un|el)\\s+)?(?:sms|mensaje de texto)\\s+(?:a\\s+)?(.+?)(?:\\s+(?:diciendo|con el texto|que diga)\\s+(.+))?$", RegexOption.IGNORE_CASE).matchEntire(raw)
        if (sms != null && Regex("\\s(?:o|y)\\s").containsMatchIn(WakeWordMatcher.normalize(sms.groupValues[1]))) return LocalResolution.Clarify("Especifica un solo destinatario para el SMS.")
        if (sms != null) return LocalResolution.Execute(LocalCommand(LocalAction.SMS, sms.groupValues[1].trim(), sms.groupValues[2].takeIf { it.isNotBlank() }))
        // An application without a recipient is never a request to read WhatsApp notifications.
        val app = Regex("^(?:por favor\\s+)?(?:abre|abrir|inicia|iniciar)(?:\\s+la\\s+aplicaci[oó]n)?\\s+(.+)$", RegexOption.IGNORE_CASE).matchEntire(raw)
        if (app != null && Regex("^(?:el |la )?(?:chat|mensaje|conversacion)\\b").containsMatchIn(WakeWordMatcher.normalize(app.groupValues[1]))) return LocalResolution.NotLocal
        if (app != null && !Regex("^(?:el |la )?(?:chat|mensaje|conversacion)\\b").containsMatchIn(WakeWordMatcher.normalize(app.groupValues[1]))) {
            val target = app.groupValues[1].trim()
            // Preserve the existing explicit 'WhatsApp de <contacto>' chat command.
            if (Regex("^(?:el )?(?:whatsapp|wasap) (?:de|con) ").containsMatchIn(WakeWordMatcher.normalize(target))) return LocalResolution.NotLocal
            return LocalResolution.Execute(LocalCommand(LocalAction.OPEN_APP, target))
        }
        val call = CommandRegistry.parseCall(raw)
        if (call?.actionType == ActionType.LLAMADA_NORMAL) return if (call.contactName.isNullOrBlank())
            LocalResolution.Clarify("¿A qué contacto quieres llamar?") else LocalResolution.Execute(LocalCommand(LocalAction.CALL, call.contactName))
        if (call != null) return LocalResolution.NotLocal // Existing audited WhatsApp routes retain their behavior.
        val legacyMessage = Regex("^(?:manda|envia|escribe|responde|contesta|contestale|mandale|enviale|escribele)\\b").containsMatchIn(norm) &&
            !norm.contains("sms") && !norm.contains("mensaje de texto")
        if (legacyMessage) return LocalResolution.NotLocal
        if (Regex("^(?:por favor )?(?:abre|abrir|inicia|iniciar|llama|llamar|marca|marcar|haz una llamada|quiero llamar|enciende|apaga|sube|baja|pon|programa|despiertame|corta|cuelga|activa|desactiva)\\b").containsMatchIn(norm) || (Regex("^(?:manda|envia|enviale|escribe)\\b").containsMatchIn(norm) && (norm.contains("sms") || norm.contains("mensaje de texto"))))
            return LocalResolution.Clarify("No puedo ejecutar esa orden local con seguridad. Especifica la acción y sus datos; no la enviaré a Gemini.")
        return LocalResolution.NotLocal
    }

    fun alarm(raw: String, tomorrow: Boolean): LocalResolution {
        val normalized = WakeWordMatcher.normalize(raw)
        val match = Regex("(?:a las?|para las?)\\s+(.+?)(?:\\s+(?:de la manana|de la tarde|de la noche|manana))?$").find(normalized)
        var time = match?.groupValues?.get(1) ?: return LocalResolution.Clarify("¿A qué hora${if (tomorrow) " mañana" else ""}? Indica hora y minutos.", tomorrow)
        val words = mapOf("una" to "1", "uno" to "1", "dos" to "2", "tres" to "3", "cuatro" to "4", "cinco" to "5", "seis" to "6", "siete" to "7", "ocho" to "8", "nueve" to "9", "diez" to "10", "once" to "11", "doce" to "12")
        words.forEach { (word, number) -> time = time.replace(Regex("\\b$word\\b"), number) }
        time = time.replace("y media", "30").replace("y cuarto", "15").replace(" y ", " ")
        val fields = Regex("^(\\d{1,2})(?:[ :]+(\\d{1,2}))?$").matchEntire(time.trim())
            ?: return LocalResolution.Clarify("No entendí la hora. Por ejemplo: a las siete y media.", tomorrow)
        var hour = fields.groupValues[1].toInt(); val minute = fields.groupValues[2].toIntOrNull() ?: 0
        if ((normalized.contains("de la tarde") || normalized.contains("de la noche")) && hour in 1..11) hour += 12
        if (normalized.contains("de la manana") && hour == 12) hour = 0
        if (hour !in 0..23 || minute !in 0..59) return LocalResolution.Clarify("Indica una hora válida entre 0 y 23 y minutos entre 0 y 59.", tomorrow)
        return LocalResolution.Execute(LocalCommand(LocalAction.ALARM, hour = hour, minute = minute, tomorrow = tomorrow))
    }
}

fun interface LocalActionExecutor { suspend fun execute(command: LocalCommand): LocalOutcome }
data class LocalOutcome(val message: String, val verified: Boolean = false, val needsInteraction: Boolean = false, val clarifyContact: LocalCommand? = null)

/** Explicitly consumed local failures/clarifications cannot fall through to the external provider. */
class LocalCommandCoordinator(private val executor: LocalActionExecutor) {
    private val mutex = kotlinx.coroutines.sync.Mutex()
    suspend fun handle(text: String): LocalOutcome? = mutex.withLock { handleSerial(text) }
    private var pendingAlarm: Boolean? = null
    private var pendingContact: LocalCommand? = null
    private suspend fun handleSerial(text: String): LocalOutcome? {
        if (WakeWordMatcher.normalize(text) in setOf("cancela", "cancelar", "no")) {
            if (pendingAlarm != null || pendingContact != null) { pendingAlarm = null; pendingContact = null; return LocalOutcome("Configuración de alarma cancelada.") }
        }
        var resolution = LocalCommandResolver.resolve(text)
        if (resolution == LocalResolution.NotLocal && pendingContact != null) resolution = LocalResolution.Execute(pendingContact!!.copy(parameter = text.trim()))
        if (resolution == LocalResolution.NotLocal && pendingAlarm != null) resolution = LocalCommandResolver.alarm(text, pendingAlarm!!)
        when (resolution) {
            is LocalResolution.Execute -> {
                pendingAlarm = null; pendingContact = null
                val result = try { executor.execute(resolution.command) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { LocalOutcome("La acción local falló. No se ha confirmado ni se enviará a Gemini.") }
                pendingContact = result.clarifyContact
                return result
            }
            is LocalResolution.Clarify -> { pendingAlarm = resolution.alarmTomorrow; return LocalOutcome(resolution.message) }
            LocalResolution.NotLocal -> return null
        }
    }
}

class LocalQueryBoundary(private val coordinator: LocalCommandCoordinator) {
    suspend fun dispatch(text: String, onLocal: suspend (LocalOutcome) -> Unit, otherwise: suspend () -> Unit) {
        val local = coordinator.handle(text)
        if (local != null) onLocal(local) else otherwise()
    }
}
