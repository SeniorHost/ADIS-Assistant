package com.example.ui.screens

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.service.WakeWordForegroundService
import com.example.util.WakeWordMatcher
import com.example.voice.session.*

@Composable
fun VoiceTuningCards() {
    val context = LocalContext.current
    val store = remember(context) { VoiceSettingsStore(context) }
    var settings by remember { mutableStateOf(store.read()) }
    val calibration by VoiceCalibrationController.state.collectAsState()
    var notice by remember { mutableStateOf("") }
    DisposableEffect(store) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> settings = store.read() }
        store.preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            store.preferences.unregisterOnSharedPreferenceChangeListener(listener)
            if (VoiceCalibrationController.running) VoiceCalibrationController.cancel()
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sensibilidad de Oye ADIS", style = MaterialTheme.typography.titleMedium)
            Text("Se ajustan el umbral acústico, la estabilidad de los parciales y la confianza por palabra cuando Vosk la entrega. Vosk no tiene un control nativo de sensibilidad. Los cambios se aplican a la siguiente frase sin reiniciar el teléfono.", style = MaterialTheme.typography.bodySmall)
            listOf(
                Triple(WakeWordMatcher.Sensitivity.STRICT, "Conservadora", "Exige Oye ADIS y mayor estabilidad y energía; reduce falsas activaciones."),
                Triple(WakeWordMatcher.Sensitivity.NORMAL, "Equilibrada", "Equilibra respuesta, ruido y variantes verificadas."),
                Triple(WakeWordMatcher.Sensitivity.BROAD, "Alta", "Acepta más variantes verificadas y un umbral menor; puede aumentar falsas activaciones.")
            ).forEach { (level, title, detail) ->
                Row {
                    RadioButton(settings.sensitivity == level, { store.save(settings.copy(sensitivity = level)) })
                    Column { Text(title); Text(detail, style = MaterialTheme.typography.bodySmall) }
                }
            }
            Text("Silencio inicial: ${settings.initialSilenceMs / 1000} s")
            Slider(settings.initialSilenceMs.toFloat(), { store.save(settings.copy(initialSilenceMs = it.toLong())) }, valueRange = 4000f..15000f, steps = 10)
            Text("Pausa para terminar: ${settings.endSilenceMs} ms")
            Slider(settings.endSilenceMs.toFloat(), { store.save(settings.copy(endSilenceMs = it.toLong())) }, valueRange = 700f..2200f, steps = 14)
            Text("Duración máxima de frase: ${settings.maxSpeechMs / 1000} s")
            Slider(settings.maxSpeechMs.toFloat(), { store.save(settings.copy(maxSpeechMs = it.toLong())) }, valueRange = 15000f..60000f, steps = 8)
            Text("La frase termina por silencio, no al vencer una espera fija. Al superar el máximo se cancela sin ejecutar una orden recortada.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { store.reset(); notice = "Sensibilidad, ruido y tiempos restaurados." }) { Text("Restaurar valores predeterminados") }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Calibrar Oye ADIS", style = MaterialTheme.typography.titleMedium)
            Text("Se comprobará el micrófono, se medirán 4 segundos de ruido, cinco repeticiones y otros 4 segundos sin hablar. Durante la calibración no se ejecutan órdenes. No se guarda audio ni se identifica tu voz.", style = MaterialTheme.typography.bodySmall)
            Text(calibration.message)
            Text("Repeticiones: ${calibration.attempts}/5 · Reconocidas: ${calibration.recognized} · Activaciones durante silencio: ${calibration.falseWakes}")
            calibration.noiseRms?.let { Text("Ruido RMS normalizado: %.4f".format(it)) }
            Text(calibration.meanConfidence?.let { "Confianza media de palabras disponible: %.2f".format(it) } ?: "Confianza por palabra: aún no disponible; no se estima artificialmente.", style = MaterialTheme.typography.bodySmall)
            when (calibration.stage) {
                CalibrationStage.IDLE, CalibrationStage.ERROR, CalibrationStage.COMPLETE -> {
                    Button(onClick = { notice = ""; WakeWordForegroundService.startCalibration(context) }) { Text(if (calibration.stage == CalibrationStage.IDLE) "Comenzar calibración" else "Repetir calibración") }
                    if (calibration.stage == CalibrationStage.COMPLETE) {
                        Text("Recomendación: ${calibration.recommendation?.let { when (it) { WakeWordMatcher.Sensitivity.STRICT -> "Conservadora"; WakeWordMatcher.Sensitivity.NORMAL -> "Equilibrada"; WakeWordMatcher.Sensitivity.BROAD -> "Alta" } } ?: "Calidad insuficiente; conserva los ajustes actuales"}")
                        Button(enabled = calibration.recommendation != null && calibration.recognized >= 3, onClick = {
                            notice = if (VoiceCalibrationController.save(context)) "Configuración guardada y aplicada al detector." else "No hay suficientes datos válidos. Repite la calibración."
                        }) { Text("Guardar recomendación") }
                    }
                }
                CalibrationStage.PROMPT -> Button(onClick = { VoiceCalibrationController.repeatPhrase() }) { Text("Repetir Oye ADIS (${calibration.attempts + 1}/5)") }
                else -> LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (VoiceCalibrationController.running) TextButton(onClick = { VoiceCalibrationController.cancel() }) { Text("Cancelar") }
            if (notice.isNotBlank()) Text(notice)
        }
    }
}
