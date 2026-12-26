package dev.vyu.launcher

import android.content.Intent
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Test

class RecoveryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val changed = Layout(listOf(Tile("0:demo/Main"),null,null,null))
    private fun isolated(test: (File) -> Unit) {
        val directory = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(),"recovery").toFile()
        try { test(directory) } finally { directory.deleteRecursively() }
    }

    @Test fun unreadableHomeSurvivesEditsAndRestart() = isolated { dir ->
        val file = File(dir,"home.bin")
        for (bytes in listOf(byteArrayOf(0,0,0,3,1),byteArrayOf(0,0,0,9))) {
            file.writeBytes(bytes)
            File(dir,"home-recovery.bin").delete()
            val store = HomeStore(dir)
            assertNull(store.restore())
            assertTrue(store.recovering)
            store.write(changed)
            assertEquals(changed,HomeStore(dir).restore())
            assertArrayEquals(bytes,file.readBytes())
        }
    }
    @Test fun cleanAndOversized() = isolated { dir ->
        val store = HomeStore(dir)
        assertNull(store.restore())
        assertFalse(store.recovering)
        store.write(changed)
        assertEquals(changed,store.restore())
        val file = File(dir,"home.bin")
        RandomAccessFile(file,"rw").use { it.setLength(HomeStore.MAX_LAYOUT_BYTES+1) }
        assertNull(store.restore())
        assertTrue(store.recovering)
        store.write(changed)
        assertEquals(HomeStore.MAX_LAYOUT_BYTES+1,file.length())
    }
    @Test fun invalidRecoveryNeverOverwritesEitherFile() = isolated { dir ->
        val files = listOf("home.bin","home-recovery.bin").map { File(dir,it).apply { writeText("broken") } }
        val store = HomeStore(dir)
        assertNull(store.restore())
        assertTrue(runCatching { store.write(changed) }.isFailure)
        files.forEach { assertEquals("broken",it.readText()) }
    }
    @Test fun recognizeOnlyHomeEntry() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        assertTrue(home.isHomeEntry())
        assertFalse(Intent(home).setData(Uri.parse("content://demo/ignored")).isHomeEntry())
        assertFalse(Intent(home).addCategory(Intent.CATEGORY_LAUNCHER).isHomeEntry())
        assertFalse(Intent(home).setAction(Intent.ACTION_VIEW).isHomeEntry())
    }
}
