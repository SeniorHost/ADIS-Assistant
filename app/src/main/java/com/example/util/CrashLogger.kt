package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashLogger {
    private const val TAG = "CrashLogger"
    private const val FILE_NAME = "crash_log.txt"

    fun init(context: Context) {
        val appContext = context.applicationContext
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                recordCrash(appContext, thread, throwable)
            } catch (e: Exception) {
                Log.e(TAG, "Fallo al guardar registro de error: ${e.message}", e)
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun recordCrash(context: Context, thread: Thread, throwable: Throwable) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val stackTrace = sw.toString()

        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val logContent = buildString {
            append("--- REPORTE DE ERROR NO CONTROLADO ---\n")
            append("Fecha: ").append(dateStr).append("\n")
            append("Hilo: ").append(thread.name).append(" (id: ").append(thread.id).append(")\n")
            append("Tipo: ").append(throwable.javaClass.name).append("\n")
            append("Mensaje: ").append(throwable.message ?: "Sin mensaje").append("\n")
            append("Detalle del StackTrace:\n")
            append(stackTrace)
            append("\n--------------------------------------\n")
        }

        try {
            val file = File(context.filesDir, FILE_NAME)
            file.writeText(logContent)
            Log.e(TAG, "Error no controlado registrado con éxito en $FILE_NAME")
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo escribir en archivo de log", e)
        }
    }

    fun getLatestCrashLog(context: Context): String? {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (file.exists() && file.length() > 0) {
                file.readText()
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error leyendo $FILE_NAME: ${e.message}")
            null
        }
    }

    fun clearCrashLog(context: Context): Boolean {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (file.exists()) {
                file.delete()
            } else {
                true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error borrando $FILE_NAME: ${e.message}")
            false
        }
    }

    fun copyCrashToClipboard(context: Context): Boolean {
        val log = getLatestCrashLog(context) ?: return false
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = ClipData.newPlainText("Registro de Error Adis", log)
            clipboard?.setPrimaryClip(clip)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Error copiando al portapapeles: ${e.message}")
            false
        }
    }
}
