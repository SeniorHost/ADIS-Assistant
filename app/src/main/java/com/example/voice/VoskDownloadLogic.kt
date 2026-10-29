package com.example.voice

import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.max

object VoskDownloadLogic {

    fun isModelValid(dir: File): Boolean {
        if (!dir.isDirectory) return false
        return File(dir, "am/final.mdl").isFile &&
            File(dir, "conf/model.conf").isFile &&
            File(dir, "graph").isDirectory
    }

    /** Busca la carpeta que contiene el modelo (puede venir anidada hasta 3 niveles). */
    fun findModelRoot(dir: File, depth: Int = 0): File? {
        if (isModelValid(dir)) return dir
        if (depth >= 3) return null
        val children = dir.listFiles() ?: return null
        for (child in children) {
            if (child.isDirectory) {
                val found = findModelRoot(child, depth + 1)
                if (found != null) return found
            }
        }
        return null
    }

    fun dirSize(dir: File): Long =
        if (!dir.exists()) 0L else dir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()

    /** "bytes 1000-2000/3000" -> (inicio=1000, total=3000). total = -1 si es "*". */
    fun parseContentRange(header: String?): Pair<Long, Long>? {
        if (header == null) return null
        val m = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""").find(header.trim()) ?: return null
        val start = m.groupValues[1].toLongOrNull() ?: return null
        val total = m.groupValues[3].toLongOrNull() ?: -1L
        return start to total
    }

    fun percent(downloaded: Long, total: Long): Int {
        val denom = max(total, downloaded)
        if (denom <= 0L) return 0
        return ((downloaded * 100) / denom).toInt().coerceIn(0, 99)
    }

    fun formatSpeed(bytesPerSecond: Double): String =
        String.format(Locale.US, "%.1f MB/s", bytesPerSecond / (1024.0 * 1024.0))

    fun formatEta(seconds: Long): String = when {
        seconds < 0 -> "Calculando..."
        seconds < 60 -> "$seconds s"
        else -> "${seconds / 60} min ${seconds % 60} s"
    }

    /** Descomprime con protección contra Zip Slip. Lanza SecurityException si una entrada intenta salir de la carpeta. */
    fun unzipSafely(
        zip: File,
        target: File,
        checkCancelled: () -> Unit = {},
        onProgress: (Int) -> Unit = {}
    ) {
        val canonicalTarget = target.canonicalPath + File.separator
        ZipFile(zip).use { zf ->
            val entries = zf.entries().toList()
            val total = max(entries.size, 1)
            var lastUpdate = 0L
            for ((index, entry) in entries.withIndex()) {
                checkCancelled()
                val outFile = File(target, entry.name)
                if (!outFile.canonicalPath.startsWith(canonicalTarget)) {
                    throw SecurityException("Entrada de zip no permitida: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    zf.getInputStream(entry).use { input ->
                        FileOutputStream(outFile).use { out -> input.copyTo(out) }
                    }
                }
                val now = System.currentTimeMillis()
                if (now - lastUpdate >= 250) {
                    onProgress(((index + 1) * 100) / total)
                    lastUpdate = now
                }
            }
        }
        onProgress(100)
    }
}
