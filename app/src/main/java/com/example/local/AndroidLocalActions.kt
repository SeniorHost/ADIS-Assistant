package com.example.local

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.actions.WhatsAppController
import com.example.ui.overlay.OrbOverlayManager
import com.example.util.WakeWordMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** No provider references; Android outcomes distinguish dispatch, user confirmation and verified state. */
class AndroidLocalActions(
    private val context: Context,
    private val dispatch: (Intent, String) -> LocalOutcome = { intent, purpose -> AndroidActionLauncher(context).launch(intent, purpose) }
) : LocalActionExecutor {
    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    override suspend fun execute(command: LocalCommand): LocalOutcome = withContext(Dispatchers.Main.immediate) {
        try {
            when (command.action) {
                LocalAction.OPEN_APP -> openApp(command.parameter)
                LocalAction.ALARM -> {
                    if (command.hour == null) LocalOutcome("Falta la hora de la alarma.") else dispatch(Intent(AlarmClock.ACTION_SET_ALARM).apply {
                        putExtra(AlarmClock.EXTRA_HOUR, command.hour)
                        putExtra(AlarmClock.EXTRA_MINUTES, command.minute)
                        putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                        putExtra(AlarmClock.EXTRA_MESSAGE, if (command.tomorrow) "ADIS: confirmar para mañana" else "Alarma de ADIS")
                    }, if (command.tomorrow) "configurar la alarma; confirma mañana y la hora en Reloj" else "configurar la alarma; confirma la hora en Reloj")
                }
                LocalAction.TORCH -> torch(command.enabled)
                LocalAction.VOLUME -> {
                    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    if (audio.isVolumeFixed) LocalOutcome("Android mantiene un volumen fijo en este dispositivo.") else {
                        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (command.enabled) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                        val after = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                        when {
                            after != before -> LocalOutcome("Volumen multimedia ${if (after > before) "subido" else "bajado"}.", verified = true)
                            (command.enabled && after == audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) || (!command.enabled && after == 0) -> LocalOutcome("El volumen multimedia ya está en su límite.", verified = true)
                            else -> LocalOutcome("Android no confirmó el cambio de volumen.")
                        }
                    }
                }
                LocalAction.CALL, LocalAction.SMS -> contactAction(command)
                LocalAction.END_CALL -> {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) LocalOutcome("Esta versión de Android no permite a ADIS finalizar llamadas. Usa la pantalla de llamada.")
                    else if (!granted(Manifest.permission.ANSWER_PHONE_CALLS)) LocalOutcome("Falta permiso para finalizar llamadas. Concédelo en el diagnóstico de ADIS o usa la pantalla de llamada.")
                    else {
                        val telecom = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                        @Suppress("DEPRECATION") val ended = telecom.endCall()
                        if (ended) LocalOutcome("Android confirmó el fin de la llamada.", verified = true)
                        else LocalOutcome("Android no finalizó una llamada. Puede no haber una activa o exigir la app de teléfono predeterminada.")
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (_: SecurityException) { LocalOutcome("Android rechazó la acción por permisos o restricciones del sistema. Revisa el diagnóstico de ADIS.")
        } catch (_: Exception) { LocalOutcome("Android no pudo completar la acción. No se ha confirmado su ejecución.") }
    }

    private fun openApp(target: String): LocalOutcome {
        val norm = WakeWordMatcher.normalize(target).replace(Regex("^(?:el|la) "), "")
        val pm = context.packageManager
        val intent = when (norm) {
            "ajustes", "configuracion", "configuraciones" -> Intent(Settings.ACTION_SETTINGS)
            "camara", "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "whatsapp", "wasap", "guasap" -> pm.getLaunchIntentForPackage("com.whatsapp") ?: pm.getLaunchIntentForPackage("com.whatsapp.w4b")
            "instagram" -> pm.getLaunchIntentForPackage("com.instagram.android")
            else -> {
                val matches = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .filter { WakeWordMatcher.normalize(it.loadLabel(pm).toString()) == norm }.distinctBy { it.activityInfo.packageName }
                if (matches.size > 1) return LocalOutcome("Hay varias aplicaciones con ese nombre. Especifica cuál quieres abrir.")
                matches.singleOrNull()?.activityInfo?.packageName?.let { pm.getLaunchIntentForPackage(it) }
            }
        } ?: return LocalOutcome("No encontré una aplicación instalada y visible con ese nombre.")
        return dispatch(intent, "abrir $target")
    }

    private fun contactAction(command: LocalCommand): LocalOutcome {
        if (!granted(Manifest.permission.READ_CONTACTS)) return LocalOutcome("Falta permiso de contactos. Concédelo en ADIS.")
        val contacts = WhatsAppController(context).findContacts(command.parameter)
        if (contacts.isEmpty()) return LocalOutcome("No encontré ese contacto.")
        if (contacts.size != 1) return LocalOutcome("Encontré varios contactos o números. Especifica el nombre completo; si sigue habiendo varios números, elige desde Contactos. No he seleccionado ninguno.", clarifyContact = command)
        val number = contacts.single().phoneNumber.filter { it.isDigit() || it == '+' }
        if (number.isBlank()) return LocalOutcome("El contacto no tiene un número utilizable.")
        if (command.action == LocalAction.SMS) return dispatch(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).apply {
            command.text?.let { putExtra("sms_body", it) }
        }, "preparar el SMS; revisa destinatario y texto y confirma el envío en Mensajes")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return dispatch(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)), "abrir el marcador; confirma la llamada en Teléfono")
        (context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).placeCall(Uri.fromParts("tel", number, null), android.os.Bundle())
        return LocalOutcome("Solicitud de llamada enviada a Android. No puedo confirmar que haya conectado.", needsInteraction = true)
    }

    private suspend fun torch(enabled: Boolean): LocalOutcome {
        if (!granted(Manifest.permission.CAMERA)) return LocalOutcome("Falta permiso de cámara para controlar la linterna. Concédelo en el diagnóstico de ADIS.")
        val camera = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = camera.cameraIdList.firstOrNull { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: return LocalOutcome("No hay una linterna disponible en este dispositivo.")
        val confirmed = withTimeoutOrNull(1800L) {
            suspendCancellableCoroutine<Boolean> { continuation ->
                val callback = object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, value: Boolean) {
                        if (cameraId == id && value == enabled && continuation.isActive) continuation.resume(true)
                    }
                    override fun onTorchModeUnavailable(cameraId: String) {
                        if (cameraId == id && continuation.isActive) continuation.resume(false)
                    }
                }
                camera.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
                continuation.invokeOnCancellation { camera.unregisterTorchCallback(callback) }
                try {
                    camera.setTorchMode(id, enabled)
                } catch (e: Exception) {
                    camera.unregisterTorchCallback(callback)
                    if (continuation.isActive) continuation.resume(false)
                }
                // Callback unregisters after the first result via the completion handler below.
                Handler(Looper.getMainLooper()).postDelayed({ camera.unregisterTorchCallback(callback) }, 1900L)
            }
        } == true
        return if (confirmed) LocalOutcome("Linterna ${if (enabled) "encendida" else "apagada"} confirmada por Android.", verified = true)
        else LocalOutcome("Android no confirmó el cambio de linterna. La cámara puede estar ocupada.")
    }
}

class AndroidActionLauncher(private val context: Context) {
    fun launch(intent: Intent, purpose: String): LocalOutcome {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) == null) return LocalOutcome("No hay una aplicación compatible para esta acción.")
        if (OrbOverlayManager.canLaunchUserInterface()) {
            context.startActivity(intent)
            return LocalOutcome("Solicitud enviada a Android para $purpose.", needsInteraction = true)
        }
        // Android 10–15 may block silent background activity starts. A tap is an explicit user action.
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            return LocalOutcome("Abre ADIS para continuar: Android requiere interacción visible o permiso de notificaciones para $purpose.", needsInteraction = true)
        val notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifications.createNotificationChannel(NotificationChannel("adis_local_actions", "Acciones locales ADIS", NotificationManager.IMPORTANCE_DEFAULT))
        val pending = PendingIntent.getActivity(context, 2002, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        notifications.notify(2002, NotificationCompat.Builder(context, "adis_local_actions").setSmallIcon(R.drawable.ic_adis_logo_neon)
            .setContentTitle("ADIS: confirma la acción").setContentText("Toca para $purpose").setContentIntent(pending).setAutoCancel(true).build())
        return LocalOutcome("Toca la notificación de ADIS para $purpose.", needsInteraction = true)
    }
}
