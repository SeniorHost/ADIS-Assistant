package com.example.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

object PerformanceTier {
    fun areAnimationsDisabled(context: Context): Boolean {
        return try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
            scale == 0f
        } catch (_: Exception) {
            false
        }
    }

    fun isLowEndDevice(context: Context): Boolean {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                am.isLowRamDevice
            } else false
        } catch (_: Exception) {
            false
        }
    }
}

@Composable
fun <T> rememberAdisAnimationSpec(
    durationMillis: Int = 200
): AnimationSpec<T> {
    val context = LocalContext.current
    return remember(context, durationMillis) {
        if (PerformanceTier.areAnimationsDisabled(context)) {
            snap()
        } else if (PerformanceTier.isLowEndDevice(context)) {
            tween(durationMillis = (durationMillis / 2).coerceAtLeast(100))
        } else {
            tween(durationMillis = durationMillis.coerceIn(150, 250))
        }
    }
}
