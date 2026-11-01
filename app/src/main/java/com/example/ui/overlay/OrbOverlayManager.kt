package com.example.ui.overlay

import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.example.data.model.AssistantState
import com.example.engine.AdisEngine
import com.example.ui.components.OrbPanelView
import com.example.ui.components.OrbPresentation
import com.example.ui.components.OrbMotion
import com.example.ui.components.OrbVisualState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Single owner. Both conversation and this native window use the unchanged EnergyOrbView. */
class OrbOverlayManager private constructor(private val context: Application) {
    private val handler = Handler(Looper.getMainLooper())
    private val engine = AdisEngine.getInstance(context)
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: OrbPanelView? = null
    private var attachFailure = ""
    private var wakeRequested = false
    private var amplitude = 0f
    private val controller = OverlayController(object : OverlayWindow {
        override fun show(): Boolean {
            if (view != null) return true
            val available = context.resources.displayMetrics.widthPixels / context.resources.displayMetrics.density
            val orbSize = OrbPresentation.sizeDp(available, true)
            val candidate = OrbPanelView(context, orbSize).apply {
                contentDescription = "ADIS: toca para escuchar una orden offline"
                setOrbClickListener { engine.toggleListening() }
            }
            val width = ((orbSize + 30) * context.resources.displayMetrics.density).toInt()
            val height = ((orbSize + 40) * context.resources.displayMetrics.density).toInt()
            val params = WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = (96 * context.resources.displayMetrics.density).toInt()
            }
            return try { windowManager.addView(candidate, params); view = candidate; true }
            catch (error: Exception) {
                attachFailure = error.javaClass.simpleName
                if (candidate.isAttachedToWindow) try { windowManager.removeViewImmediate(candidate) } catch (_: Exception) { }
                false
            }
        }
        override fun update(state: OrbVisualState, amplitude: Float) {
            view?.update(state, amplitude)
        }
        override fun hide() {
            view?.let { try { windowManager.removeViewImmediate(it) } catch (_: Exception) { } }
            view = null
        }
    })
    private val endWakeLease = Runnable { wakeRequested = false; reconcile() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { reconcile() }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            combine(engine.assistantState, engine.visualError, appVisible) { state, error, visible -> Triple(state, error, visible) }
                .collect { reconcile() }
        }
        scope.launch {
            combine(engine.voiceManager.audioAmplitude, engine.audioLevel) { speech, mic -> maxOf(speech, mic) }
                .collect { amplitude = it; if (controller.attached) view?.update(OrbMotion.state(engine.assistantState.value, engine.visualError.value), it) }
        }
    }

    private fun requestWake() {
        wakeRequested = true
        controller.retry()
        handler.removeCallbacks(endWakeLease)
        handler.postDelayed(endWakeLease, 12000L)
        reconcile() // Not dependent on the lifetime of a SPEAKING/IDLE StateFlow emission.
    }

    private fun reconcile() {
        val interactive = (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
        val unlocked = !(context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        val decision = OverlayPolicy.decide(appVisible.value, Settings.canDrawOverlays(context), interactive && unlocked,
            engine.assistantState.value != AssistantState.IDLE, wakeRequested)
        if (decision != OverlayPolicy.Decision.SHOW) controller.retry()
        val showing = controller.render(decision, OrbMotion.state(engine.assistantState.value, engine.visualError.value), amplitude)
        actualVisible = showing
        _diagnostic.value = if (controller.failed) "No se pudo adjuntar el orbe ($attachFailure). Revisa Mostrar sobre otras apps y repite Oye ADIS."
        else when (decision) {
            OverlayPolicy.Decision.SHOW -> "Orbe adjunto a WindowManager"
            OverlayPolicy.Decision.APP_VISIBLE -> "Orbe flotante oculto: ADIS está visible"
            OverlayPolicy.Decision.PERMISSION_REQUIRED -> "Falta Mostrar sobre otras apps. Concédelo en Ajustes de ADIS."
            OverlayPolicy.Decision.SCREEN_LOCKED -> "Pantalla apagada o bloqueada: desbloquea para mostrar el orbe"
            OverlayPolicy.Decision.IDLE -> "En espera de activación; el orbe está retirado"
        }
    }

    companion object {
        private val appVisible = MutableStateFlow(false)
        private val _diagnostic = MutableStateFlow("Overlay aún no inicializado")
        val diagnostic: StateFlow<String> = _diagnostic
        @Volatile private var actualVisible = false
        @Volatile private var instance: OrbOverlayManager? = null
        fun canLaunchUserInterface(): Boolean = appVisible.value || actualVisible
        fun setAppVisible(visible: Boolean) { appVisible.value = visible }
        fun onWakeDetected(context: Context) {
            init(context)
            val manager = instance ?: return
            if (Looper.myLooper() == Looper.getMainLooper()) manager.requestWake() else manager.handler.post { manager.requestWake() }
        }
        fun init(context: Context) {
            if (instance == null) synchronized(this) {
                if (instance == null) instance = OrbOverlayManager(context.applicationContext as Application)
            }
        }
    }
}
