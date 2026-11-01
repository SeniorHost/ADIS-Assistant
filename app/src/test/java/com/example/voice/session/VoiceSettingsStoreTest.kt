package com.example.voice.session

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.util.WakeWordMatcher
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class VoiceSettingsStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    @Test fun sensitivityNoiseAndTimingPersistAcrossStoreRecreation() {
        val expected = VoiceSettings(WakeWordMatcher.Sensitivity.STRICT, .01f, 12000, 1800, 45000)
        VoiceSettingsStore(context).save(expected)
        assertEquals(expected, VoiceSettingsStore(context).read())
        VoiceSettingsStore(context).reset(); assertEquals(VoiceSettings(), VoiceSettingsStore(context).read())
    }
    @Test fun invalidSettingsAreBoundedAndLegacySensitivityIsRespected() {
        val store = VoiceSettingsStore(context); store.preferences.edit().clear().putString("sensitivity", "BROAD").apply()
        assertEquals(WakeWordMatcher.Sensitivity.BROAD, store.read().sensitivity)
        store.save(VoiceSettings(noiseRms = Float.NaN, initialSilenceMs = 0, endSilenceMs = 1, maxSpeechMs = Long.MAX_VALUE))
        val value = store.read(); assertEquals(.002f, value.noiseRms, .0001f)
        assertEquals(4000L, value.initialSilenceMs); assertEquals(700L, value.endSilenceMs); assertEquals(60000L, value.maxSpeechMs)
        store.reset()
    }
    @Test fun detectorReceivesPreferenceChangesWithoutPhoneRestart() {
        val store = VoiceSettingsStore(context); store.reset()
        var active = store.read()
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> active = store.read() }
        store.preferences.registerOnSharedPreferenceChangeListener(listener)
        store.save(active.copy(sensitivity = WakeWordMatcher.Sensitivity.STRICT))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(WakeWordMatcher.Sensitivity.STRICT, active.sensitivity)
        assertTrue(active.voiceThreshold > VoiceSettings().voiceThreshold)
        store.preferences.unregisterOnSharedPreferenceChangeListener(listener); store.reset()
    }
}
