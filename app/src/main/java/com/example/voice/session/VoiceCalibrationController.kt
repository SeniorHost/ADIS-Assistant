package com.example.voice.session

import android.content.Context
import android.os.SystemClock
import com.example.service.WakeWordForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** UI/service bridge: owns only numeric statistics while the existing recorder owns the microphone. */
object VoiceCalibrationController {
    private val session = VoiceCalibrationSession()
    private val _state = MutableStateFlow(session.snapshot)
    val state: StateFlow<CalibrationSnapshot> = _state
    val running get() = synchronized(session) { session.running }
    fun prepare() { synchronized(session) { session.prepare(SystemClock.elapsedRealtime()); publish() } }
    fun ready() { synchronized(session) { if (session.snapshot.stage == CalibrationStage.PREPARING) { session.ready(SystemClock.elapsedRealtime()); publish() } } }
    fun repeatPhrase() { synchronized(session) { session.beginRepetition(SystemClock.elapsedRealtime()); publish() }; WakeWordForegroundService.resetCalibrationSegment() }
    fun frame(now: Long, rms: Float) { synchronized(session) { session.frame(now, rms); publish() } }
    fun transcript(now: Long, text: String, confidence: Float?) { synchronized(session) { session.transcript(now, text, confidence); publish() } }
    fun tick() { synchronized(session) { session.tick(SystemClock.elapsedRealtime()); publish() } }
    fun fail(message: String) { synchronized(session) { session.fail(message); publish() } }
    fun cancel() { synchronized(session) { session.reset(); publish() }; WakeWordForegroundService.resetCalibrationSegment() }
    fun save(context: Context): Boolean {
        val s = state.value
        val level = s.recommendation ?: return false
        if (s.stage != CalibrationStage.COMPLETE || s.recognized < 3 || s.noiseRms == null) return false
        val store = VoiceSettingsStore(context)
        store.save(store.read().copy(sensitivity = level, noiseRms = s.noiseRms))
        return true
    }
    private fun publish() { _state.value = session.snapshot }
}
