package com.example.service

import android.app.Service
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.example.MainActivity
import com.example.engine.AdisEngine
import com.example.data.model.AssistantState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Compact translucent version of the main ADIS energy orb, shown above other apps. */
class AdisFloatingOrbService : Service() {
    private var manager: WindowManager? = null
    private var orb: View? = null
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        manager = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val path = Path()
            private var phase = 0f
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val cx = width / 2f
                val cy = height / 2f
                val radius = width * 0.32f
                val state = AdisEngine.getInstance(applicationContext).assistantState.value
                val speed = when (state) {
                    AssistantState.IDLE -> 0.025f
                    AssistantState.LISTENING -> 0.075f
                    AssistantState.THINKING -> 0.11f
                    AssistantState.SPEAKING -> 0.14f
                }
                phase += speed
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                for (layer in 0..5) {
                    path.reset()
                    val shift = layer * 0.47f
                    for (i in 0..160) {
                        val a = i / 160f * (2f * PI).toFloat()
                        val r = radius * (0.65f + layer * 0.07f) * (1f + sin(a * 3f + phase + shift) * 0.12f)
                        val x = cx + cos(a + phase * 0.11f + shift) * r
                        val y = cy + sin(a + phase * 0.11f + shift) * r * (0.76f + sin(phase + shift) * 0.15f)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    val color = when (layer % 3) { 0 -> Color.CYAN; 1 -> Color.rgb(172, 66, 255); else -> Color.rgb(255, 101, 230) }
                    paint.strokeWidth = 2.5f * resources.displayMetrics.density
                    paint.shader = LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius,
                        intArrayOf(Color.TRANSPARENT, color, Color.rgb(145, 248, 255), Color.TRANSPARENT),
                        null, Shader.TileMode.CLAMP)
                    canvas.drawPath(path, paint)
                }
                paint.shader = null
                postInvalidateDelayed(33)
            }
        }
        val size = (88 * resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            android.graphics.PixelFormat.TRANSLUCENT)
        params.gravity = Gravity.TOP or Gravity.END
        params.y = (130 * resources.displayMetrics.density).toInt()
        params.x = (12 * resources.displayMetrics.density).toInt()
        view.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
        }
        try { manager?.addView(view, params); orb = view } catch (_: Exception) { stopSelf() }
    }
    override fun onDestroy() {
        orb?.let { try { manager?.removeView(it) } catch (_: Exception) {} }
        orb = null
        super.onDestroy()
    }
}
