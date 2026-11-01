package com.example.ui.components

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Shared bounded renderer: no bitmaps, particles, blur layers or allocations in the frame loop. */
class EnergyOrbView(context: Context) : View(context) {
    var state = OrbVisualState.IDLE
    var amplitude = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ribbons = Array(8) { Path() }
    private val colors = intArrayOf(0xFF00E5FF.toInt(), 0xFF2979FF.toInt(), 0xFF9D4DFF.toInt())
    private val shaders = arrayOfNulls<Shader>(3)
    private var halo: Shader? = null
    private var phase = 0f
    private var lastFrame = 0L
    private var smoothedAmplitude = 0f
    private var animating = true
    private val nextFrame = Runnable { invalidate() }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { setAnimating(intent?.action == Intent.ACTION_SCREEN_ON) }
    }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = minOf(w, h) * 0.42f
        if (r <= 0) return
        for (i in shaders.indices) shaders[i] = LinearGradient(w * 0.15f, h * 0.15f, w * 0.85f, h * 0.85f,
            intArrayOf(Color.TRANSPARENT, colors[i], 0xFFB2FFFF.toInt(), colors[(i + 1) % 3], Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        halo = RadialGradient(w / 2f, h / 2f, r * 1.18f, intArrayOf(0x071453FF, 0x202979FF, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(0.10f)
        lastFrame = now
        val target = if (amplitude.isFinite()) amplitude.coerceIn(0f, 1f) else 0f
        smoothedAmplitude += (target - smoothedAmplitude) * 0.24f
        val motion = OrbMotion.forState(state, smoothedAmplitude)
        phase = (phase + dt * motion.speed) % (PI.toFloat() * 200f)
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(width, height) * 0.39f
        paint.style = Paint.Style.FILL; paint.shader = halo; paint.alpha = 255
        canvas.drawCircle(cx, cy, r * 1.18f, paint)
        paint.style = Paint.Style.STROKE
        for (layer in ribbons.indices) {
            val path = ribbons[layer]; path.rewind()
            val shift = layer * 0.68f
            for (i in 0..96) {
                val angle = i * (2f * PI.toFloat() / 96f)
                val radius = r * (0.83f + 0.11f * sin(shift + phase * 0.33f)) *
                    (1f + motion.deformation * sin(angle * 3f + phase * 1.7f + shift))
                val x = cx + cos(angle + shift * 0.24f) * radius
                val y = cy + sin(angle + shift * 0.24f) * radius * (0.68f + 0.22f * sin(phase * 0.45f + shift))
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close(); paint.shader = shaders[layer % 3]
            paint.strokeWidth = r * 0.045f; paint.alpha = 30
            canvas.drawPath(path, paint)
            paint.strokeWidth = r * 0.009f; paint.alpha = 190
            canvas.drawPath(path, paint)
        }
        // Subtle internal A filament, fully translucent.
        val mark = ribbons[0]; mark.rewind()
        mark.moveTo(cx - r * 0.24f, cy + r * 0.26f); mark.quadTo(cx, cy - r * 0.65f, cx + r * 0.24f, cy + r * 0.26f)
        mark.quadTo(cx, cy + r * 0.06f, cx - r * 0.24f, cy + r * 0.26f)
        paint.shader = shaders[0]; paint.alpha = 130; paint.strokeWidth = r * 0.014f
        canvas.drawPath(mark, paint)
        if (state == OrbVisualState.ERROR) {
            paint.shader = null; paint.color = 0xFFDE9DAB.toInt(); paint.alpha = 160
            canvas.drawCircle(cx, cy + r * 1.08f, r * 0.035f, paint)
        }
        if (animating && isShown && windowVisibility == VISIBLE) {
            removeCallbacks(nextFrame); postDelayed(nextFrame, motion.frameDelayMs)
        }
    }
    fun setAnimating(enabled: Boolean) {
        animating = enabled; lastFrame = 0; removeCallbacks(nextFrame)
        if (enabled) invalidate()
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ContextCompat.registerReceiver(context, screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        setAnimating((context.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive)
    }
    override fun onDetachedFromWindow() { context.unregisterReceiver(screenReceiver); removeCallbacks(nextFrame); lastFrame = 0; super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) { lastFrame = 0; invalidate() } else removeCallbacks(nextFrame)
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}

@Composable
fun EnergyOrb(state: OrbVisualState, amplitude: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AndroidView(factory = { EnergyOrbView(it) }, modifier = modifier, update = { view ->
        view.state = state; view.amplitude = amplitude
        view.contentDescription = when (state) {
            OrbVisualState.IDLE -> "ADIS inactivo. Toca para hablar"
            OrbVisualState.LISTENING -> "ADIS escuchando"
            OrbVisualState.PROCESSING -> "ADIS procesando"
            OrbVisualState.SPEAKING -> "ADIS hablando"
            OrbVisualState.ERROR -> "ADIS requiere atención. Revisa el mensaje de error"
        }
        view.setOnClickListener { onClick() }
        view.invalidate()
    })
}
