package com.example

import android.app.Application
import com.example.data.local.AdisDatabase
import com.example.engine.AdisEngine
import com.example.ui.overlay.OrbOverlayManager
import com.example.util.CrashLogger
import com.example.voice.VoskModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AdisApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: AdisDatabase
        private set

    lateinit var engine: AdisEngine
        private set

    override fun onCreate() {
        super.onCreate()
        // Inicializar captura de errores no controlados para diagnóstico de estabilidad
        CrashLogger.init(this)
        database = AdisDatabase.getInstance(this)
        engine = AdisEngine.getInstance(this)
        OrbOverlayManager.init(this)
        applicationScope.launch { VoskModelManager.checkModelStatus(this@AdisApplication) }
        VoskModelManager.onModelInstalled = {
            if (com.example.service.WakeWordForegroundService.isServiceRunning.value) {
                com.example.service.WakeWordForegroundService.stopService(this)
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    com.example.service.WakeWordForegroundService.startService(this)
                }, 300)
            }
        }
    }
}
