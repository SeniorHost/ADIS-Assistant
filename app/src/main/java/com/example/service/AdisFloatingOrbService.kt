package com.example.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.example.ui.overlay.OrbOverlayManager

/** Compatibility entry point: the singleton manager exclusively owns the overlay window. */
class AdisFloatingOrbService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        OrbOverlayManager.init(applicationContext)
        stopSelf()
    }
}
