package com.example.voice

import android.content.Context
import com.example.service.WakeWordForegroundService

/** Recognition transport, separate from intent parsing and all external query providers. */
interface OfflineCommandInput {
    val ownsEndpointing: Boolean get() = false
    fun start(onText: (String) -> Unit, onError: (String) -> Unit, onReady: () -> Unit = {}): Boolean
    fun stop()
}

class ServiceCommandInput(private val context: Context) : OfflineCommandInput {
    override val ownsEndpointing = true
    override fun start(onText: (String) -> Unit, onError: (String) -> Unit, onReady: () -> Unit): Boolean =
        WakeWordForegroundService.listenForCommand(context, onText, onError, onReady)
    override fun stop() { WakeWordForegroundService.cancelCommandListening() }
}
