package com.example.ui.components

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** The same accessible, high-contrast label and renderer are used inside Compose and WindowManager. */
class OrbPanelView @JvmOverloads constructor(context: Context, orbSizeDp: Float = 118f) : LinearLayout(context) {
    val orb = EnergyOrbView(context)
    private val label = TextView(context)
    init {
        orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        val density = resources.displayMetrics.density
        val size = (orbSizeDp * density).toInt()
        addView(orb, LayoutParams(size, size))
        label.apply {
            gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setShadowLayer(3f * density, 0f, density, Color.BLACK)
            setPadding((12 * density).toInt(), (5 * density).toInt(), (12 * density).toInt(), (5 * density).toInt())
            background = GradientDrawable().apply { setColor(0xE010182D.toInt()); cornerRadius = 14f * density }
            maxLines = 2
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        update(OrbVisualState.IDLE, 0f)
    }
    fun setOrbSizeDp(sizeDp: Float) {
        val size = (sizeDp * resources.displayMetrics.density).toInt()
        if (orb.layoutParams.width != size) orb.layoutParams = LayoutParams(size, size)
    }
    fun update(state: OrbVisualState, amplitude: Float) {
        orb.state = state; orb.amplitude = amplitude
        val nextLabel = OrbPresentation.label(state)
        if (label.text != nextLabel) label.text = nextLabel
        orb.contentDescription = "ADIS: ${label.text}"
        orb.invalidate()
    }
    fun setOrbClickListener(action: () -> Unit) { orb.setOnClickListener { action() } }
}
