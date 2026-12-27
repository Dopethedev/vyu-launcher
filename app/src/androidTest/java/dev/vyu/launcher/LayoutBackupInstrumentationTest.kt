package dev.vyu.launcher

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LayoutBackupInstrumentationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val context = instrumentation.targetContext

    private fun isolated(test: (File) -> Unit) {
        val dir = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "backup").toFile()
        try { test(dir) } finally { dir.deleteRecursively() }
    }

    private fun waitFor(selector: BySelector): UiObject2 {
        val found = device.wait(Until.findObject(selector), 3000)
        if (found != null) return found
        if (android.os.Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        return requireNotNull(device.wait(Until.findObject(selector), 7000)) { "Missing $selector" }
    }

    private fun text(id: Int) = By.text(context.getString(id))
    private fun pause() { Thread.sleep(550) }

    private fun saved() = runBlocking(storageDispatcher) {
        requireNotNull(HomeStore(context.filesDir).restore())
    }

    @Test fun exportImportReconcileAndHomeStoreRoundTrip() = isolated { dir ->
        val photoToken = "sky-12345678-1234-1234-1234-123456789abc.jpg"
        val original = Layout(
            listOf(
                Tile("0:com.vyu.phone/.Dialer"),
                null,
                Tile("0:com.vyu.cam/.Camera"),
                Tile("0:com.vyu.missing/.DockApp"),
                Tile(CLOCK),
                Tile("#work", "Work", listOf("0:com.vyu.mail/.Main", "0:com.vyu.gone/.Main")),
                null,
                Tile("0:com.vyu.maps/.Maps")
            ),
            Preset.Apex.applyTo(Look()).copy(
                wall = photoToken,
                large = true,
                reduced = true,
                showStatus = false,
                chargeAnimation = false,
                hideBeforeTyping = true,
                dragOnlyEditing = true
            )
        )
        val backupFile = File(dir, BACKUP_FILE_NAME)
        val backupUri = Uri.fromFile(backupFile)

        assertTrue(runBlocking { exportBackupToUri(context, backupUri, original) })
        assertTrue(backupFile.isFile)
        val raw = backupFile.readBytes()
        assertEquals("VYUB", raw.copyOf(4).toString(Charsets.US_ASCII))
        assertFalse(raw.toString(Charsets.ISO_8859_1).contains("sky-"))

        val imported = requireNotNull(runBlocking { importBackupFromUri(context, backupUri) })
        assertEquals(sanitizeForExport(original), imported)
        assertEquals("tide", imported.look.wall)
        assertEquals("apex", imported.look.iconSet)

        val installed = listOf(
            App(
                "0:com.vyu.phone/.Dialer",
                "Phone",
                -1,
                ComponentName("com.vyu.phone", "com.vyu.phone.Dialer"),
                "v1"
            ),
            App(
                "12:com.vyu.cam/.Camera",
                "Camera",
                -1,
                ComponentName("com.vyu.cam", "com.vyu.cam.Camera"),
                "v1"
            ),
            App(
                "12:com.vyu.mail/.Main",
                "Mail",
                -1,
                ComponentName("com.vyu.mail", "com.vyu.mail.Main"),
                "v1"
            ),
            App(
                "12:com.vyu.maps/.Maps",
                "Maps",
                -1,
                ComponentName("com.vyu.maps", "com.vyu.maps.Maps"),
                "v1"
            )
        )
        val reconciled = reconcileBackup(imported, installed, capacity = 20)
        assertEquals(5, reconciled.shortcuts)
        assertEquals(1, reconciled.folders)
        assertEquals(2, reconciled.skippedApps)
        assertEquals(Preset.Tide.label, reconciled.themeLabelRes)
        assertEquals(
            listOf(Tile("0:com.vyu.phone/.Dialer"), null, Tile("12:com.vyu.cam/.Camera"), null),
            reconciled.layout.slots.take(DOCK)
        )
        assertEquals(listOf("12:com.vyu.mail/.Main"), reconciled.layout[DOCK + 1]?.children)

        val storeDir = File(dir, "store").apply { mkdirs() }
        val store = HomeStore(storeDir)
        assertNull(store.restore())
        store.write(reconciled.layout)
        assertEquals(reconciled.layout, HomeStore(storeDir).restore())

        // Corrupt a single payload byte and ensure import rejects it.
        raw[raw.lastIndex] = (raw[raw.lastIndex].toInt() xor 0x01).toByte()
        backupFile.writeBytes(raw)
        assertNull(runBlocking { importBackupFromUri(context, backupUri) })

        // Reject files larger than MAX_BACKUP_FILE_BYTES without OOM.
        val oversized = File(dir, "oversized.vyu")
        oversized.outputStream().use { out ->
            val chunk = ByteArray(8192)
            var remaining = MAX_BACKUP_FILE_BYTES + 1
            while (remaining > 0) {
                val n = minOf(chunk.size, remaining)
                out.write(chunk, 0, n)
                remaining -= n
            }
        }
        assertNull(runBlocking { importBackupFromUri(context, Uri.fromFile(oversized)) })
    }

    @Test fun settingsPanelRendersBackupSectionAndActions() {
        Configurator.getInstance().waitForIdleTimeout = 1000
        context.startActivity(
            Intent(Intent.ACTION_MAIN)
                .setClass(context, MainActivity::class.java)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        waitFor(text(R.string.search))
        pause()

        val original = saved()
        val status = By.desc(context.getString(R.string.settings))
        val done = By.desc(context.getString(R.string.done))
        if (original.look.showStatus) {
            waitFor(status).click()
        } else {
            val cell = By.pkg(context.packageName).desc(java.util.regex.Pattern.compile(".+"))
            val point = waitFor(cell).visibleCenter
            assertTrue(device.swipe(point.x, point.y, point.x, point.y, 190))
            waitFor(text(R.string.edit))
            pause()
            waitFor(text(R.string.settings)).click()
        }
        waitFor(done)
        pause()

        val x = device.displayWidth / 2
        val height = device.displayHeight
        fun scrollUntilVisible(id: Int): UiObject2 {
            val selector = text(id)
            for (attempt in 1..4) {
                if (device.hasObject(selector)) break
                device.swipe(x, height * 70 / 100, x, height * 40 / 100, 24)
                pause()
            }
            return waitFor(selector)
        }

        scrollUntilVisible(R.string.backup_section)
        scrollUntilVisible(R.string.export_layout)
        scrollUntilVisible(R.string.import_layout)
        scrollUntilVisible(R.string.backup_hint)

        waitFor(done).click()
        waitFor(text(R.string.search))
        assertEquals(original, saved())
    }
}
