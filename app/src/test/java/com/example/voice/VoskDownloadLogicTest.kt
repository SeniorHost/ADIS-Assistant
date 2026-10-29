package com.example.voice

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipOutputStream

class VoskDownloadLogicTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun testIsModelValid() {
        val root = tempFolder.newFolder("model")
        assertFalse(VoskDownloadLogic.isModelValid(root))
        
        File(root, "am").mkdirs()
        File(root, "am/final.mdl").createNewFile()
        File(root, "conf").mkdirs()
        File(root, "conf/model.conf").createNewFile()
        File(root, "graph").mkdirs()
        
        assertTrue(VoskDownloadLogic.isModelValid(root))
    }

    @Test
    fun testFindModelRoot() {
        val root = tempFolder.newFolder("model")
        val amDir = File(root, "am")
        amDir.mkdirs()
        File(amDir, "final.mdl").createNewFile()
        File(root, "conf").mkdirs()
        File(root, "conf/model.conf").createNewFile()
        File(root, "graph").mkdirs()

        val subDir = tempFolder.newFolder("model/sub")
        
        // El test original fallaba porque subDir no contenía el modelo.
        // findModelRoot busca recursivamente Hacia arriba o hacia abajo?
        // En VoskDownloadLogic.kt:
        // fun findModelRoot(dir: File, depth: Int = 0): File? { ... }
        // Si dir no es válido, busca en sus hijos.
        
        // Para que encuentre 'root' desde 'subDir', la lógica actual no funciona,
        // porque busca en los hijos, no en los padres.
        
        // Reintentemos el test con una estructura que sea encontrada:
        val modelFolder = tempFolder.newFolder("model_inner")
        File(modelFolder, "am").mkdirs()
        File(modelFolder, "am/final.mdl").createNewFile()
        File(modelFolder, "conf").mkdirs()
        File(modelFolder, "conf/model.conf").createNewFile()
        File(modelFolder, "graph").mkdirs()
        
        val outerDir = tempFolder.newFolder("outer")
        val innerDir = File(outerDir, "inner")
        innerDir.mkdirs()
        
        // movemos el modelo dentro
        modelFolder.copyRecursively(File(innerDir, "model"))
        
        assertEquals(File(innerDir, "model"), VoskDownloadLogic.findModelRoot(outerDir))
    }

    @Test
    fun testUnzipSafely() {
        val zipFile = tempFolder.newFile("test.zip")
        val target = tempFolder.newFolder("target")
        
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("test.txt"))
            zos.write("hello".toByteArray())
            zos.closeEntry()
        }
        
        VoskDownloadLogic.unzipSafely(zipFile, target)
        assertTrue(File(target, "test.txt").exists())
        assertEquals("hello", File(target, "test.txt").readText())
    }

    @Test(expected = SecurityException::class)
    fun testUnzipSafelyZipSlip() {
        val zipFile = tempFolder.newFile("evil.zip")
        val target = tempFolder.newFolder("target")
        
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("../evil.txt"))
            zos.write("evil".toByteArray())
            zos.closeEntry()
        }
        
        VoskDownloadLogic.unzipSafely(zipFile, target)
    }

    @Test
    fun testParseContentRange() {
        assertEquals(100L to 1000L, VoskDownloadLogic.parseContentRange("bytes 100-199/1000"))
        assertEquals(0L to -1L, VoskDownloadLogic.parseContentRange("bytes 0-9/*"))
        assertNull(VoskDownloadLogic.parseContentRange("invalid"))
    }
    
    @Test
    fun testPercent() {
        assertEquals(0, VoskDownloadLogic.percent(0, 0))
        assertEquals(50, VoskDownloadLogic.percent(50, 100))
        assertEquals(99, VoskDownloadLogic.percent(100, 100))
    }

    @Test
    fun testFormatSpeedEta() {
        assertEquals("1.0 MB/s", VoskDownloadLogic.formatSpeed(1024.0 * 1024.0))
        assertEquals("Calculando...", VoskDownloadLogic.formatEta(-1))
        assertEquals("50 s", VoskDownloadLogic.formatEta(50))
        assertEquals("1 min 0 s", VoskDownloadLogic.formatEta(60))
    }
}
