package dev.vyu.launcher

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ArrangementStoreTest {
    private val dock = listOf(Tile("phone"), null, Tile("camera"), null)
    private val existing = Tile("#existing", "Work", listOf("mail", "notes"))
    private val initial = Layout(
        dock + listOf(Tile("maps"), null, existing, Tile(CLOCK), null, Tile("travel")),
        Look(wall = "sky-local.jpg")
    )
    private val grouped = Layout(
        dock + listOf(existing, Tile("#new", "Trips", listOf("maps", "travel")), Tile(CLOCK)),
        Look(style = Finish.Tinted, wall = "volt")
    )

    private fun isolated(test: (File) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "arrangement").toFile()
        try { test(dir) } finally { dir.deleteRecursively() }
    }

    @Test fun restoresPositionsAndFoldersAcrossRestartKeepingCurrentTheme() = isolated { dir ->
        val store = HomeStore(dir)
        assertNull(store.restore())
        store.write(initial)
        store.write(grouped, initial)
        val reopened = HomeStore(dir)
        assertEquals(grouped, reopened.restore())
        assertEquals(Layout(initial.slots), reopened.savedArrangement)
        val restored = requireNotNull(grouped.restoringSlotsOf(reopened.savedArrangement))
        assertEquals(initial.copy(look = grouped.look), restored)
        assertNull(restored.restoringSlotsOf(reopened.savedArrangement))
        reopened.write(restored, reopened.savedArrangement)
        assertEquals(restored, HomeStore(dir).restore())
    }

    @Test fun rejectsChangesToShortcutMembership() {
        assertNull(grouped.restoringSlotsOf(null))
        assertNull(grouped.remove("notes").restoringSlotsOf(initial))
        assertNull(grouped.remove(CLOCK).restoringSlotsOf(initial))
        assertNull(grouped.add("photos").restoringSlotsOf(initial))
        assertNull(grouped.remove("mail").add("photos").restoringSlotsOf(initial))
        assertNull(grouped.restoringSlotsOf(initial.put(5, Tile("maps"))))
    }

    @Test fun onlyLastOrganizationIsKeptAndRecoveryCannotReplaceIt() = isolated { dir ->
        val store = HomeStore(dir)
        store.restore()
        store.write(grouped, initial)
        val reordered = grouped.move("maps", DOCK + 4)
        store.write(reordered, grouped)
        val reopened = HomeStore(dir)
        assertEquals(reordered, reopened.restore())
        assertEquals(grouped.slots, reopened.savedArrangement?.slots)
        val snapshot = File(dir, "home-before-organize.bin")
        val bytes = snapshot.readBytes()
        File(dir, "home.bin").writeText("broken")
        assertNull(reopened.restore())
        assertTrue(reopened.recovering)
        assertNull(reopened.savedArrangement)
        assertTrue(runCatching { reopened.write(initial, grouped) }.isFailure)
        assertArrayEquals(bytes, snapshot.readBytes())
    }

    @Test fun corruptSnapshotDoesNotTriggerHomeRecovery() = isolated { dir ->
        val store = HomeStore(dir)
        store.restore()
        store.write(initial)
        // Simulate a snapshot that fails validation before the new Home can commit.
        assertTrue(runCatching { store.write(grouped, initial.put(5, Tile("maps"))) }.isFailure)
        assertEquals(initial, store.restore())
        assertFalse(store.recovering)
        assertNull(store.savedArrangement)
        store.write(grouped, initial)
        assertEquals(grouped, store.restore())
        assertEquals(initial.slots, store.savedArrangement?.slots)
    }
}
