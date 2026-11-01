package com.example.voice.session

import com.example.util.WakeWordMatcher

enum class CalibrationStage { IDLE, PREPARING, NOISE, PROMPT, REPETITION, CHECK_FALSE_WAKES, COMPLETE, ERROR }
data class CalibrationSnapshot(
    val stage: CalibrationStage = CalibrationStage.IDLE, val attempts: Int = 0, val recognized: Int = 0,
    val noiseRms: Float? = null, val signalRms: Float? = null, val meanConfidence: Float? = null,
    val falseWakes: Int = 0, val recommendation: WakeWordMatcher.Sensitivity? = null,
    val message: String = "No se conserva audio. La calibración no identifica a una persona."
)

/** Statistics from the live Vosk stream. Stores no PCM or transcript and has finite sample windows. */
class VoiceCalibrationSession(private val repetitions: Int = 5) {
    var snapshot = CalibrationSnapshot(); private set
    private var phaseStart = 0L
    private var noiseFrames = mutableListOf<Float>()
    private var signalSum = 0.0; private var signalFrames = 0
    private var confidenceSum = 0.0; private var confidenceCount = 0
    private var baselineSpeech = false
    val running get() = snapshot.stage in setOf(CalibrationStage.PREPARING, CalibrationStage.NOISE, CalibrationStage.PROMPT, CalibrationStage.REPETITION, CalibrationStage.CHECK_FALSE_WAKES)
    fun prepare(now: Long) { reset(); phaseStart = now; snapshot = snapshot.copy(stage = CalibrationStage.PREPARING, message = "Comprobando micrófono y modelo Vosk…") }
    fun ready(now: Long) { phaseStart = now; snapshot = snapshot.copy(stage = CalibrationStage.NOISE, message = "Guarda silencio durante 4 segundos para medir el ruido ambiental.") }
    fun beginRepetition(now: Long) {
        if (snapshot.stage != CalibrationStage.PROMPT) return
        phaseStart = now; snapshot = snapshot.copy(stage = CalibrationStage.REPETITION, message = "Di solamente Oye ADIS, con tu voz normal.")
    }
    fun frame(now: Long, rms: Float) {
        if (!running) return
        if (rms.isFinite() && rms >= 0f) {
            if (snapshot.stage == CalibrationStage.NOISE && noiseFrames.size < 200) noiseFrames.add(rms)
            if (snapshot.stage == CalibrationStage.REPETITION && rms > (snapshot.noiseRms ?: 0.002f) * 2.1f) { signalSum += rms; signalFrames++ }
        }
        tick(now)
    }
    fun transcript(now: Long, text: String, confidence: Float?) {
        if (!running || text.isBlank()) return
        val match = WakeWordMatcher.match(text)
        if (snapshot.stage == CalibrationStage.NOISE || snapshot.stage == CalibrationStage.CHECK_FALSE_WAKES) {
            if (match.matched) { baselineSpeech = true; snapshot = snapshot.copy(falseWakes = snapshot.falseWakes + 1) }
            return
        }
        if (snapshot.stage != CalibrationStage.REPETITION) return
        val accepted = match.matched && match.isJustActivation
        if (confidence != null && confidence.isFinite() && confidence in 0f..1f) { confidenceSum += confidence; confidenceCount++ }
        recordAttempt(now, accepted)
    }
    private fun recordAttempt(now: Long, accepted: Boolean) {
        val count = snapshot.attempts + 1
        snapshot = snapshot.copy(attempts = count, recognized = snapshot.recognized + if (accepted) 1 else 0,
            signalRms = if (signalFrames > 0) (signalSum / signalFrames).toFloat() else null,
            meanConfidence = if (confidenceCount > 0) (confidenceSum / confidenceCount).toFloat() else null)
        phaseStart = now
        snapshot = if (count >= repetitions) snapshot.copy(stage = CalibrationStage.CHECK_FALSE_WAKES,
            message = "Guarda silencio otros 4 segundos: se observarán activaciones potenciales, sin ejecutar acciones.")
        else snapshot.copy(stage = CalibrationStage.PROMPT, message = "Repetición $count de $repetitions evaluada. Pulsa para la siguiente.")
    }
    fun tick(now: Long) {
        when (snapshot.stage) {
            CalibrationStage.PREPARING -> if (now - phaseStart > 15000) fail("El micrófono/modelo no estuvo disponible. Revisa permisos y descarga Vosk.")
            CalibrationStage.NOISE -> if (now - phaseStart >= 4000) {
                if (noiseFrames.size < 8) { fail("No llegaron suficientes muestras de micrófono."); return }
                val noise = noiseFrames.sorted()[noiseFrames.size / 2].coerceAtLeast(0.0002f)
                snapshot = snapshot.copy(stage = CalibrationStage.PROMPT, noiseRms = noise,
                    message = if (baselineSpeech) "Se detectó una frase de activación durante el silencio; el entorno puede contener voces. Repite o continúa con cautela." else "Ruido medido. Pulsa y repite Oye ADIS cinco veces, con distintas distancias.")
                noiseFrames.clear()
            }
            CalibrationStage.REPETITION -> if (now - phaseStart >= 8000) recordAttempt(now, false)
            CalibrationStage.CHECK_FALSE_WAKES -> if (now - phaseStart >= 4000) {
                val ratio = snapshot.recognized.toFloat() / snapshot.attempts.coerceAtLeast(1)
                val recommendation = when {
                    snapshot.signalRms == null || snapshot.signalRms!! < (snapshot.noiseRms ?: 1f) * 2.1f || (snapshot.meanConfidence != null && snapshot.meanConfidence!! < 0.70f) -> null
                    snapshot.falseWakes > 0 || (snapshot.noiseRms ?: 0f) > 0.025f -> WakeWordMatcher.Sensitivity.STRICT
                    ratio >= 0.8f -> WakeWordMatcher.Sensitivity.NORMAL
                    snapshot.recognized >= 3 && (snapshot.noiseRms ?: 1f) < 0.01f -> WakeWordMatcher.Sensitivity.BROAD
                    else -> null
                }
                snapshot = snapshot.copy(stage = CalibrationStage.COMPLETE, recommendation = recommendation,
                    message = if (recommendation == null) "Calidad insuficiente para recomendar un cambio. Repite más cerca o con menos ruido." else "Evaluación terminada. Revisa la recomendación y guarda si estás conforme. No es reconocimiento biométrico.")
            }
            else -> Unit
        }
    }
    fun fail(message: String) { noiseFrames.clear(); snapshot = snapshot.copy(stage = CalibrationStage.ERROR, message = message) }
    fun reset() { noiseFrames.clear(); signalSum = 0.0; signalFrames = 0; confidenceSum = 0.0; confidenceCount = 0; baselineSpeech = false; snapshot = CalibrationSnapshot() }
}
