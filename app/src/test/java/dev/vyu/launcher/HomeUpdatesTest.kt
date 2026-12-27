package dev.vyu.launcher

import org.junit.Assert.*
import org.junit.Test

class HomeUpdatesTest {
    private val dock = listOf(Tile("0:phone/Main"), null, Tile("0:camera/Main"), null)
    private val original = Layout(dock + listOf(Tile("0:keep/Main"), null, Tile(CLOCK)))
    private val updates = HomeUpdates()
    private val history = History()

    @Test fun unrelatedRemovalKeepsUndoAndItsPhoto() {
        val photo = original.copy(look = Look(wall = "sky-saved.jpg", hideBeforeTyping = true))
        history.record(photo)
        updates.remove("other")
        val (home, before) = updates.reconcile(original, photo, history, 4)
        assertSame(original, home)
        assertSame(photo, before)
        assertEquals(setOf("sky-saved.jpg"), history.photoNames())
        assertSame(photo, history.undo())
    }

    @Test fun queuedRemovalsFilterDockFoldersAndPreOrganizationSnapshotOnlyOnce() {
        val folder = Tile("#work", "Work", listOf("0:demo/A", "0:demo.notes/Main", "0:gone/B"))
        val saved = Layout(dock + listOf(folder, null, Tile(CLOCK), Tile("0:demo/C")))
            .put(3, Tile("0:demo/Dock"))
        val before = saved.move("0:demo.notes/Main", DOCK + 5)
        updates.remove("demo")
        updates.remove("gone")
        updates.remove("demo")
        val (home, previous) = updates.reconcile(saved, before, history, 4)
        assertEquals(dock, home.slots.take(DOCK))
        assertEquals(listOf("0:demo.notes/Main"), home[DOCK]!!.children)
        assertNull(home[DOCK + 1])
        assertEquals(DOCK + 2, home.find(CLOCK))
        val restored = requireNotNull(home.restoringSlotsOf(previous))
        assertEquals(DOCK + 5, restored.find("0:demo.notes/Main"))
        assertFalse(restored.slots.filterNotNull().any { it.folder })
        assertTrue(home.placedIds.none { it.startsWith("0:demo/") || it.startsWith("0:gone/") })
        // A later explicit placement after reinstall is allowed.
        assertSame(saved, updates.reconcile(saved, null, history, 4).first)
    }

    @Test fun uninstallCollapsesOnlyNoOpEditsAndCannotReturnViaUndo() {
        val withAlias = original.put(DOCK + 1, Tile("0:demo/A"))
        val tinted = withAlias.copy(look = Look(style = Finish.Dark, protectPhotos = false))
        val current = tinted.put(DOCK + 3, Tile("0:demo/B"))
        history.record(original)
        history.record(withAlias)
        history.record(tinted)
        updates.remove("demo")
        val (result, _) = updates.reconcile(current, null, history, 4)
        assertEquals(original.copy(look = tinted.look), result)
        assertEquals(original, history.undo())
        assertFalse(history.canUndo)
    }

    @Test fun pendingSearchTapCannotUndoAnUninstall() {
        val visible = original.add("0:demo/A")
        updates.remove("demo")
        val current = updates.reconcile(visible, null, history, 4).first
        assertFalse(updates.canPlace("demo"))
        assertTrue(updates.canPlace("demo.other"))
        val tapped = if (updates.canPlace("demo")) current.add("0:demo/A") else current
        val bytes = java.io.ByteArrayOutputStream()
        tapped.encode(java.io.DataOutputStream(bytes))
        assertEquals(original,Layout.decode(java.io.DataInputStream(bytes.toByteArray().inputStream())))
        updates.installed("demo")
        assertTrue(updates.canPlace("demo"))
    }

    @Test fun onlyAnUntouchedNewInstallationMayRetryFirstSeed() {
        val blank = updates.empty(recovering = false)
        assertTrue(updates.awaitingSeed(blank))
        assertFalse(updates.awaitingSeed(blank.copy()))
        assertFalse(updates.awaitingSeed(null))
        val edited = blank.copy(look = Look(wall = "volt"))
        updates.reconcile(edited, null, history, 4)
        assertFalse(updates.awaitingSeed(edited))
        assertFalse(updates.awaitingSeed(blank))
        assertFalse(updates.awaitingSeed(updates.empty(recovering = true)))
    }

    @Test fun reinstallBeforeReconcilePreservesShortcutAndSnapshot() {
        val saved = original.put(DOCK + 1, Tile("0:demo/A")).put(DOCK + 3, Tile("0:gone/B"))
        val before = saved.move("0:demo/A", DOCK + 4)
        val earlier = saved.copy(look = Look(wall = "volt"))
        history.record(earlier)
        updates.remove("demo")
        updates.remove("gone")
        assertFalse(updates.canPlace("demo"))
        updates.installed("demo")
        assertTrue(updates.canPlace("demo"))
        assertFalse(updates.canPlace("gone"))
        val (home, snapshot) = updates.reconcile(saved, before, history, 4)
        assertEquals(DOCK + 1, home.find("0:demo/A"))
        assertEquals(-1, home.find("0:gone/B"))
        assertEquals(DOCK + 4, requireNotNull(snapshot).find("0:demo/A"))
        assertEquals(-1, snapshot.find("0:gone/B"))
        assertEquals(earlier.withoutPackage("gone", 4), history.undo())
    }

    @Test fun reinstallDuringAwaitingSeedKeepsFreshlySeededApp() {
        val blank = updates.empty(recovering = false)
        assertTrue(updates.awaitingSeed(blank))
        updates.remove("demo")
        assertFalse(updates.canPlace("demo"))
        updates.installed("demo")
        assertTrue(updates.canPlace("demo"))
        val seeded = Layout(dock + listOf(Tile("0:demo/Main"), Tile("0:keep/Main")))
        val (home, _) = updates.reconcile(seeded, null, history, 4)
        assertSame(seeded, home)
        assertEquals(DOCK, home.find("0:demo/Main"))
        assertFalse(updates.awaitingSeed(blank))
    }
}
