package com.example.ui.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.data.model.AssistantState
import com.example.engine.AdisEngine
import com.example.ui.components.AdisOverlayOrb
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class CustomLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    init {
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun destroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

class OrbOverlayManager private constructor(private val context: android.app.Application) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private var overlayView: ComposeView? = null
    private var lifecycleOwner: CustomLifecycleOwner? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        scope.launch {
            val engine = AdisEngine.getInstance(context)
            combine(engine.assistantState, appVisible) { state, visible -> state != AssistantState.IDLE && !visible }.collectLatest { shouldShow ->
                if (shouldShow) {
                    showOverlay(engine)
                } else {
                    if (!appVisible.value) delay(1500L)
                    if (appVisible.value || engine.assistantState.value == AssistantState.IDLE) {
                        hideOverlay()
                    }
                }
            }
        }
    }

    private fun showOverlay(engine: AdisEngine) {
        if (!Settings.canDrawOverlays(context)) return

        if (overlayView == null && windowManager != null) {
            val view = ComposeView(context).apply {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                setContent {
                    MyApplicationTheme {
                        OverlayContent(engine)
                    }
                }
            }

            lifecycleOwner = CustomLifecycleOwner().apply {
                view.setViewTreeLifecycleOwner(this)
                view.setViewTreeSavedStateRegistryOwner(this)
                view.setViewTreeViewModelStoreOwner(this)
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else
                    WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = (96 * context.resources.displayMetrics.density).toInt()
            }

            try {
                windowManager.addView(view, params)
                overlayView = view
            } catch (_: Exception) {
                view.disposeComposition()
                lifecycleOwner?.destroy()
                lifecycleOwner = null
            }
        }
    }

    private fun hideOverlay() {
        if (overlayView != null && windowManager != null) {
            try {
                windowManager.removeView(overlayView)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            overlayView?.disposeComposition()
            overlayView = null
            lifecycleOwner?.destroy()
            lifecycleOwner = null
        }
    }

    companion object {
        private val appVisible = MutableStateFlow(false)
        fun setAppVisible(visible: Boolean) { appVisible.value = visible }
        @Volatile
        private var instance: OrbOverlayManager? = null

        fun init(context: Context) {
            if (instance == null) {
                synchronized(this) {
                    if (instance == null) {
                        instance = OrbOverlayManager(context.applicationContext as android.app.Application)
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayContent(engine: AdisEngine) {
    val state by engine.assistantState.collectAsState()
    val bgAmplitude by engine.audioLevel.collectAsState()
    val voiceAmplitude by engine.voiceManager.audioAmplitude.collectAsState()
    val error by engine.visualError.collectAsState()
    val amplitude = maxOf(bgAmplitude, voiceAmplitude)
    AdisOverlayOrb(
        state = state,
        error = error,
        amplitude = amplitude,
        onClick = {
            engine.toggleListening()
        }
    )
}
