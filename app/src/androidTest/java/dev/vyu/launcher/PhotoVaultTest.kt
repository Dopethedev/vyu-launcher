package dev.vyu.launcher

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class PhotoVaultTest {
    // Exercise the Android Keystore and real file IO, but never enumerate,
    // modify or delete actual launcher files or the installed app's key.
    private class Fixture(context: Context, val root: File) : ContextWrapper(context) {
        override fun getFilesDir() = File(root,"files").apply { mkdirs() }
        override fun getCacheDir() = File(root,"cache").apply { mkdirs() }
        override fun getNoBackupFilesDir() = File(root,"no_backup").apply { mkdirs() }
        val vault = PhotoVault(this)
        val name = "sky-${UUID.randomUUID()}.jpg"
        val legacy get() = File(filesDir,name)
        val stored get() = File(File(noBackupFilesDir,"wallpapers"),name)
        val jpeg by lazy {
            val bitmap = Bitmap.createBitmap(48, 32, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(0xff5798cd.toInt())
                ByteArrayOutputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG,94,it))
                    it.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun isolated(test: Fixture.() -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "vault").toFile()
        try {
            Fixture(context,root).test()
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun encryptedRoundTripBindsNameAndRejectsTruncation() = isolated {
        vault.write(name) { it.write(jpeg) }
        val packet = stored.readBytes()
        assertFalse(legacy.exists())
        assertFalse(packet.contentEquals(jpeg))
        assertFalse(packet.copyOfRange(0,2).contentEquals(jpeg.copyOfRange(0,2)))
        assertArrayEquals(jpeg,PhotoVault(this).read(name))
        assertEquals(setOf(name),vault.entries())
        val second = "sky-${UUID.randomUUID()}.jpg"
        File(stored.parentFile,second).writeBytes(packet)
        assertNull(vault.read(second))
        assertTrue(vault.delete(second))
        stored.writeBytes(packet.copyOf(packet.size - 1))
        legacy.writeBytes(jpeg)
        assertNull(vault.read(name))
        assertFalse(vault.migrate(name))
        assertArrayEquals(jpeg,legacy.readBytes())
        assertTrue(vault.delete(name))
        assertTrue(vault.delete(name))
        assertTrue(vault.entries().isEmpty())
    }

    @Test fun migrateOnlyTheRequestedPhotoAndResumeAfterRename() = isolated {
        val other = File(filesDir,"sky-${UUID.randomUUID()}.jpg")
        other.writeBytes(jpeg)
        legacy.writeBytes(jpeg)
        assertNull(vault.read(name))
        assertTrue(vault.migrate(name))
        assertTrue(other.isFile)
        assertFalse(legacy.exists())
        assertArrayEquals(jpeg,vault.read(name))
        val packet = stored.readBytes()
        legacy.writeBytes(jpeg)
        assertTrue(PhotoVault(this).migrate(name))
        assertFalse(legacy.exists())
        assertArrayEquals(packet,stored.readBytes())
        legacy.writeBytes(jpeg + byteArrayOf(1))
        assertFalse(vault.migrate(name))
        assertTrue(legacy.isFile)
        assertArrayEquals(jpeg,vault.read(name))
        assertTrue(vault.delete(name))
        assertFalse(legacy.exists())
        assertFalse(stored.exists())
        assertEquals(setOf(other.name),vault.entries())
    }

    @Test fun failedEncodingLeavesNoPublishedFileOrTemp() = isolated {
        val failure = runCatching {
            vault.write(name) {
                it.write(ByteArray(65536))
                throw IOException("Fixture interrupted")
            }
        }
        assertTrue(failure.exceptionOrNull() is IOException)
        assertFalse(stored.exists())
        assertTrue(stored.parentFile!!.listFiles().orEmpty().isEmpty())
        assertFalse(legacy.exists())
        assertTrue(runCatching { vault.write(name) { } }.isFailure)
        assertFalse(stored.exists())
        vault.write(name) { out -> repeat(128) { out.write(jpeg) } }
        val bytes = requireNotNull(vault.read(name))
        assertEquals(jpeg.size*128,bytes.size)
        assertArrayEquals(jpeg,bytes.copyOfRange(bytes.size-jpeg.size,bytes.size))
        assertTrue(runCatching { vault.write(name) { it.write(jpeg) } }.isFailure)
        assertArrayEquals(bytes,vault.read(name))
    }

    @Test fun unavailableDirectoryIsNotReportedAsEmpty() = isolated {
        assertTrue(vault.entries().isEmpty())
        val dir = requireNotNull(stored.parentFile)
        dir.writeText("unavailable")
        assertTrue(runCatching { vault.entries() }.exceptionOrNull() is IOException)
        assertTrue(dir.delete())
        assertTrue(vault.entries().isEmpty())
    }

    @Test fun cleanupTouchesOnlyRecognizedImportFiles() = isolated {
        assertTrue(PhotoVault.accepts(name))
        val unrelated = File(filesDir,"sky-invalid.jpg").apply { writeBytes(jpeg) }
        for (invalid in listOf("../$name", "sky-abc.jpg", "$name.tmp", "/$name", unrelated.name, "home.bin")) {
            assertFalse(PhotoVault.accepts(invalid))
            assertFalse(vault.delete(invalid))
            assertFalse(vault.migrate(invalid))
            assertNull(vault.read(invalid))
            assertTrue(runCatching { vault.write(invalid) { it.write(jpeg) } }.isFailure)
        }
        stored.parentFile!!.mkdirs()
        val pending = name.removeSuffix(".jpg") + ".tmp"
        val originals = listOf(File(filesDir,pending),File(stored.parentFile,pending),
            File(cacheDir,"import-${UUID.randomUUID()}.tmp"))
        val preserved = listOf(unrelated,File(cacheDir,"import-other.tmp"),
            File(filesDir,"sky-other.tmp"),File(stored.parentFile,"other.tmp"))
        (originals + preserved).forEach { it.writeBytes(jpeg) }
        vault.clearTemps()
        assertTrue(originals.none { it.exists() })
        assertTrue(preserved.all { it.exists() })
        assertTrue(vault.entries().isEmpty())
        legacy.writeBytes(jpeg)
        assertTrue(vault.delete(name))
        assertFalse(legacy.exists())
    }
}
