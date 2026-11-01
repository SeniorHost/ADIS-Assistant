package com.example.local

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class AndroidLocalActionsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private fun register(intent: Intent, pkg: String) {
        val info = ResolveInfo().apply { activityInfo = ActivityInfo().apply {
            packageName = pkg; name = "$pkg.Main"; applicationInfo = ApplicationInfo().apply { packageName = pkg }
        } }
        shadowOf(context.packageManager).addResolveInfoForIntent(intent, info)
    }
    @Test fun whatsappLaunchIsAnAndroidAppIntentNotAReadOfNotifications() = runBlocking {
        register(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage("com.whatsapp"), "com.whatsapp")
        val intents = mutableListOf<Intent>()
        val actions = AndroidLocalActions(context) { intent, _ -> intents.add(intent); LocalOutcome("Solicitud Android", needsInteraction = true) }
        val result = actions.execute(LocalCommand(LocalAction.OPEN_APP, "WhatsApp"))
        assertEquals("com.whatsapp", intents.single().component!!.packageName)
        assertFalse(result.verified); assertTrue(result.needsInteraction)
    }
    @Test fun missingAppNeverClaimsItOpened() = runBlocking {
        var dispatched = false
        val result = AndroidLocalActions(context) { _, _ -> dispatched = true; LocalOutcome("mal") }
            .execute(LocalCommand(LocalAction.OPEN_APP, "Aplicación inexistente"))
        assertFalse(dispatched); assertFalse(result.verified); assertTrue(result.message.contains("No encontré"))
    }
    @Test fun alarmRequestsConfirmationWithoutClaimingCreationOrRepeatingWeekly() = runBlocking {
        var intent: Intent? = null
        val result = AndroidLocalActions(context) { value, _ -> intent = value; LocalOutcome("Confirma en Reloj", needsInteraction = true) }
            .execute(LocalCommand(LocalAction.ALARM, hour = 7, minute = 30, tomorrow = true))
        assertEquals(AlarmClock.ACTION_SET_ALARM, intent!!.action)
        assertEquals(7, intent!!.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertFalse(intent!!.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, true))
        assertFalse(intent!!.hasExtra(AlarmClock.EXTRA_DAYS)); assertFalse(result.verified)
    }
    @Test fun deniedPermissionsCannotPretendToCallSendOrToggleFlash() = runBlocking {
        shadowOf(context).denyPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CAMERA, Manifest.permission.ANSWER_PHONE_CALLS)
        val actions = AndroidLocalActions(context) { _, _ -> error("No debe abrir otra app") }
        for (command in listOf(LocalCommand(LocalAction.CALL, "Patrick"), LocalCommand(LocalAction.SMS, "Patrick"), LocalCommand(LocalAction.TORCH, enabled = true), LocalCommand(LocalAction.END_CALL))) {
            val result = actions.execute(command)
            assertFalse(result.verified); assertTrue(result.message.contains("permiso", ignoreCase = true))
        }
    }
    @Test fun mediaVolumeIsConfirmedByActualAudioManagerState() = runBlocking {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val result = AndroidLocalActions(context).execute(LocalCommand(LocalAction.VOLUME, enabled = true))
        assertTrue(result.verified)
        assertTrue(audio.getStreamVolume(AudioManager.STREAM_MUSIC) > before)
    }
    @Test fun settingsUsesPortableAndroidAction() = runBlocking {
        var actual: Intent? = null
        AndroidLocalActions(context) { intent, _ -> actual = intent; LocalOutcome("Solicitud") }
            .execute(LocalCommand(LocalAction.OPEN_APP, "Ajustes"))
        assertEquals(Settings.ACTION_SETTINGS, actual!!.action)
    }
}
