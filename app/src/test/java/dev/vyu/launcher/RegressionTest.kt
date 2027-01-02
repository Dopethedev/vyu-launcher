package dev.vyu.launcher

import java.io.*
import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class RegressionTest {
    private val ids=List(56) { "0:pkg/Activity$it" }
    private val initial=Layout(ids.map(::Tile))
    private fun bytes(l: Layout):ByteArray {
        val stream=ByteArrayOutputStream()
        l.encode(DataOutputStream(stream))
        return stream.toByteArray()
    }
    private fun restore(bytes:ByteArray)=Layout.decode(DataInputStream(bytes.inputStream()))

    @Test fun legacyLayoutIsPreserved() {
        // Write the old wire formats independently of the latest encoder.
        for(version in 1..4) {
            val stream=ByteArrayOutputStream()
            DataOutputStream(stream).use { data ->
                data.writeInt(version)
                data.writeInt(6)
                data.writeUTF(ids[0])
                data.writeUTF("")
                data.writeInt(0)
                repeat(4) { data.writeUTF("") }
                data.writeUTF("#1")
                data.writeUTF("Photos")
                data.writeInt(2)
                data.writeUTF(ids[1])
                data.writeUTF(ids[2])
                if(version >= 2) {
                    data.writeUTF("Clear")
                    data.writeInt(170)
                    data.writeBoolean(true)
                    data.writeUTF("sky-abc.jpg")
                    data.writeBoolean(true)
                }
                if(version >= 3) data.writeInt(39)
                if(version >= 4) {
                    data.writeBoolean(false)
                    data.writeBoolean(true)
                }
            }
            val expected=Layout(
                listOf(Tile(ids[0]),null,null,null,null,Tile("#1","Photos",ids.subList(1,3))),
                if(version == 1) Look() else
                    Look(Finish.Clear,170,true,"sky-abc.jpg",true,if(version >= 3) 39 else 28,
                        showStatus=version < 4,chargeAnimation=true)
            )
            val migrated=restore(stream.toByteArray())
            assertEquals(expected,migrated)
            assertTrue(migrated.look.protectPhotos)
            assertFalse(migrated.look.hideBeforeTyping)
            assertFalse(migrated.look.dragOnlyEditing)
            assertEquals(expected,restore(bytes(migrated)))
        }
    }
    @Test fun statusAndChargingPreferencesRoundTripIndependently() {
        val old=initial.move(ids[18],2,true,"Photos").copy(look=Look(Finish.Clear,170,true,"dawn",true))
        for(opacity in listOf(0,39,100)) {
            for(status in listOf(false,true)) for(animation in listOf(false,true)) {
                val updated=old.copy(look=old.look.copy(opacity=opacity,
                    showStatus=status,chargeAnimation=animation))
                val encoded=bytes(updated)
                assertEquals(5,DataInputStream(encoded.inputStream()).readInt())
                assertEquals(updated,restore(encoded))
            }
        }
    }
    @Test fun privacyAndDragPreferencesRoundTripIndependently() {
        val saved=Look(wall="sky-abc.jpg",showStatus=false,chargeAnimation=false)
        for(flags in 0..7) {
            val layout=initial.copy(look=saved.copy(protectPhotos=flags and 1 != 0,
                hideBeforeTyping=flags and 2 != 0, dragOnlyEditing=flags and 4 != 0))
            val encoded=bytes(layout)
            assertEquals(layout,restore(encoded))
            for(bit in 0..2) assertEquals((flags shr bit) and 1,encoded[encoded.size-3+bit].toInt())
        }
    }
    @Test fun preferencesRejectMissingOrInvalidFlags() {
        val valid=bytes(initial)
        for(index in valid.size-5..valid.lastIndex) {
            assertThrows(EOFException::class.java) { restore(valid.copyOf(index)) }
            assertThrows(IllegalArgumentException::class.java) {
                restore(valid.copyOf().apply { this[index]=2 })
            }
        }
    }
    @Test fun invalidFilesAreRejected() {
        val valid=bytes(initial)
        for(data in listOf(valid.copyOf(13),valid.copyOf().apply { this[3]=9 },
            bytes(Layout(List(4) { Tile("duplicate") })))) {
            assertTrue(runCatching { restore(data) }.isFailure)
        }
    }
    @Test fun multiStepUndoIsBounded() {
        val history=History()
        repeat(21) { history.record(initial.remove(ids[it])) }
        for (i in 20 downTo 9) {
            assertTrue(history.canUndo)
            assertEquals(initial.remove(ids[i]),history.undo())
        }
        assertFalse(history.canUndo)
        assertNull(history.undo())
    }
    @Test fun forgettingPhotosKeepsOtherUndoChoicesAndDropsEveryPhoto() {
        val history=History()
        val entries=listOf("sky-a.jpg","orbit","sky-b.jpg","sky-a.jpg","volt").mapIndexed { i,wall ->
            initial.remove(ids[i]).copy(look=Look(wall=wall,opacity=i,large=true,
                protectPhotos=false,hideBeforeTyping=true,dragOnlyEditing=true))
        }
        entries.forEach(history::record)
        val snapshot=history.photoNames()
        assertEquals(setOf("sky-a.jpg","sky-b.jpg"),snapshot)
        history.forgetPhotos()
        history.forgetPhotos()
        assertTrue(history.photoNames().isEmpty())
        assertEquals(2,snapshot.size)
        for(entry in entries.reversed()) {
            val expected=if(entry.look.wall.startsWith("sky-")) entry.copy(look=entry.look.copy(wall="tide")) else entry
            assertEquals(expected,history.undo())
        }
        assertFalse(history.canUndo)
    }
    @Test fun syncPreferencesUpdatesAllSnapshotsWithoutRewritingThemeOrSlots() {
        val history=History()
        val entries=listOf(
            initial.copy(look=Look(wall="sky-a.jpg",showStatus=false,chargeAnimation=false)),
            initial.move(ids[4],8,true,"Group").copy(look=Look(Finish.Clear,220,true,"orbit",true,37))
        )
        entries.forEach(history::record)
        history.syncPreferences(Look(wall="dawn",protectPhotos=false,hideBeforeTyping=true,dragOnlyEditing=true))
        assertEquals(setOf("sky-a.jpg"),history.photoNames())
        for(entry in entries.reversed()) {
            assertEquals(entry.copy(look=entry.look.copy(protectPhotos=false,hideBeforeTyping=true,
                dragOnlyEditing=true)),history.undo())
        }
        assertTrue(history.photoNames().isEmpty())
    }
    @Test fun tenThousandMovesKeepEveryShortcutOnce() {
        val random=Random(9427)
        val expected=ids.toSet()+CLOCK
        var layout=initial.add(CLOCK)
        repeat(10000) { iteration ->
            val tile=layout.slots.filterNotNull().random(random)
            val id=if(tile.folder && random.nextBoolean()) tile.children.random(random) else tile.id
            layout=layout.move(id,random.nextInt(90),random.nextBoolean(),"Folder")
            val all=layout.slots.filterNotNull().flatMap { it.children.ifEmpty { listOf(it.id) } }
            assertEquals(expected.size,all.size)
            assertEquals(expected,all.toSet())
            assertFalse(layout.slots.any { it?.children?.contains(CLOCK)==true })
            if(iteration%100==0) assertEquals(layout,restore(bytes(layout)))
        }
    }
    @Test fun renameAppliesOnlyToFolderId() {
        val layout=initial.move(ids[1],4,true,"Group")
        assertEquals(layout,layout.rename(ids[1],"Incorrect"))
        assertEquals(layout,layout.rename(layout[4]!!.id," "))
    }

    @Test fun uninstallAliasesDropsOnlyNewlyEmptyPages() {
        val dock=listOf(Tile("0:phone/Main"),null,null,Tile("0:demo/One"))
        val keep=Tile("0:demo.notes/Main")
        val folder=Tile("#id","Music",listOf("0:demo/FolderOnly","0:music/Main"))
        val aliases=List(180) { Tile("0:demo/Demo$it") }
        val layout=Layout(dock+keep+aliases+folder)
        val result=layout.withoutPackage("demo",24)
        assertEquals(dock.take(3)+null,result.slots.take(DOCK))
        assertEquals(DOCK,result.find(keep.id))
        assertEquals(DOCK+24+13,result.find(folder.id))
        assertEquals(listOf("0:music/Main"),result[result.find(folder.id)]!!.children)
        assertEquals(result,result.withoutPackage("demo",24))
        assertEquals(result,restore(bytes(result)))
    }

    @Test fun uninstallPreservesIntentionalHolesAndDissolvesEmptyFolder() {
        val layout=Layout(List<Tile?>(DOCK) { null })
            .put(0,Tile("#dock","Tools",listOf("0:demo/Foo")))
            .put(DOCK+4,Tile("0:demo/Second"))
            .put(DOCK+10,Tile("0:keep/Here"))
        val result=layout.withoutPackage("demo",4)
        assertNull(result[0])
        assertEquals(DOCK+6,result.find("0:keep/Here"))
        assertSame(result,result.withoutPackage("other",4))
    }

    @Test fun indexDoesNotRescanAndIncludesFolderChildren() {
        var calls = 0
        val index=SearchIndex(ids,java.util.Locale.US) { calls++; it }
        assertEquals(ids[2],index.ranked(ids[2]).first())
        assertEquals(56,index.ranked("ACTIVITY").size)
        assertEquals(ids.size,calls)
        val folder=initial.move(ids[1],5,true,"Test")
        assertTrue(folder.placedIds.containsAll(ids))
        assertFalse(folder.remove(ids[1]).placedIds.contains(ids[1]))
    }
    @Test fun layoutRejectsTrailingDataAndInvalidChildren() {
        val trailing=bytes(initial)+byteArrayOf(0)
        val nested=initial.put(0,Tile("#group","Bad",listOf("#nested")))
        val blank=initial.put(0,Tile("#group","Bad",listOf("  ")))
        val huge=initial.put(0,Tile("x".repeat(2049)))
        for(data in listOf(trailing,bytes(nested),bytes(blank),bytes(huge))) {
            assertTrue(runCatching { restore(data) }.isFailure)
        }
    }

    @Test fun layoutRejectsSyntheticNonClockTileWithoutChildren() {
        val fakeFolder = initial.put(0, Tile("#empty"))
        val fakeOrganized = initial.put(DOCK, Tile("#organized/Chat"))
        for (bad in listOf(fakeFolder, fakeOrganized)) {
            assertThrows(IllegalArgumentException::class.java) { restore(bytes(bad)) }
        }
        val withClock = initial.put(0, Tile(CLOCK))
        assertEquals(withClock, restore(bytes(withClock)))
    }

    @Test fun moveNeverGroupsSyntheticNonFolderTiles() {
        val synthetic = initial.put(0, Tile("#ghost"))
        val movedSource = synthetic.move("#ghost", 1, group = true, name = "Bad")
        assertFalse(movedSource.slots.filterNotNull().any { it.folder })
        assertEquals(1, movedSource.find("#ghost"))
        val movedTarget = synthetic.move(ids[1], 0, group = true, name = "Bad")
        assertFalse(movedTarget.slots.filterNotNull().any { it.folder })
        assertEquals(0, movedTarget.find(ids[1]))
        assertEquals(1, movedTarget.find("#ghost"))
    }

    @Test fun nonStudioStyleEncodesVersion5EvenWithStaleIconSet() {
        for (style in listOf(Finish.Default, Finish.Dark, Finish.Clear)) {
            val stale = initial.copy(look = Look(style = style, iconSet = Preset.Himal.wall))
            val encoded = bytes(stale)
            assertEquals(5, DataInputStream(encoded.inputStream()).readInt())
            assertEquals(stale.copy(look = stale.look.copy(iconSet = "")), restore(encoded))
        }
        val invalidSet = initial.copy(look = Look(style = Finish.Tinted, iconSet = "tide"))
        val invalidBytes = bytes(invalidSet)
        assertEquals(5, DataInputStream(invalidBytes.inputStream()).readInt())
        assertEquals(invalidSet.copy(look = invalidSet.look.copy(iconSet = "")), restore(invalidBytes))
        val studio = initial.copy(look = Preset.Himal.applyTo(Look()))
        val studioBytes = bytes(studio)
        assertEquals(6, DataInputStream(studioBytes.inputStream()).readInt())
        assertEquals(studio, restore(studioBytes))
    }

    @Test fun estimatedPageCapacityHandlesPhoneTabletAndInvalidMetrics() {
        assertEquals(24, estimatePageCapacity(0, 0, 0f, 1f))
        assertEquals(24, estimatePageCapacity(1080, 2400, Float.NaN, 1f))
        assertEquals(24, estimatePageCapacity(1080, 2400, 2.625f, 1f))
        assertEquals(16, estimatePageCapacity(720, 1280, 2f, 1f))
        assertEquals(36, estimatePageCapacity(1600, 2560, 2f, 1f))
        assertEquals(3, estimatePageCapacity(320, 480, 1.5f, 1f))
    }

    private data class CatalogEntry(val id: String, val label: String, val category: Int, val version: String)

    @Test fun cleanAppLabelTrimsWhitespaceInvisibleCharsAndFallsBack() {
        assertEquals("Alarm Clock", cleanAppLabel(" Alarm Clock", "com.clock"))
        assertEquals("Maps", cleanAppLabel("  Maps \t\n ", "com.maps"))
        assertEquals("App", cleanAppLabel("\u00A0App\u00A0", "com.app"))
        assertEquals("Camera", cleanAppLabel("\u200B\uFEFFCamera\u200B", "com.cam"))
        assertEquals("Google Play Store", cleanAppLabel(" Google Play Store ", "com.vending"))
        assertEquals("com.empty", cleanAppLabel("", "com.empty"))
        assertEquals("com.blank", cleanAppLabel("   \u00A0\u200B\uFEFF\t\n ", "com.blank"))
        assertEquals("com.null", cleanAppLabel(null, "com.null"))
    }

    @Test fun catalogSameContentChecksLocaleAndEntries() {
        assertTrue(Catalog(emptyList(), Locale.US).sameContent(Catalog(emptyList(), Locale.US)))
        assertFalse(Catalog(emptyList(), Locale.US).sameContent(Catalog(emptyList(), Locale.FRANCE)))

        val base = listOf(
            CatalogEntry("0:com.clock/.Main", "Alarm Clock", -1, "en_US:16:420:0:/base.apk#1"),
            CatalogEntry("0:com.maps/.Main", "Maps", -1, "en_US:16:420:0:/maps.apk#2")
        )
        val equal = listOf(
            CatalogEntry("0:com.clock/.Main", "Alarm Clock", -1, "en_US:16:420:0:/base.apk#1"),
            CatalogEntry("0:com.maps/.Main", "Maps", -1, "en_US:16:420:0:/maps.apk#2")
        )
        val renamed = listOf(
            CatalogEntry("0:com.clock/.Main", "Clock", -1, "en_US:16:420:0:/base.apk#1"),
            CatalogEntry("0:com.maps/.Main", "Maps", -1, "en_US:16:420:0:/maps.apk#2")
        )
        val updatedVersion = listOf(
            CatalogEntry("0:com.clock/.Main", "Alarm Clock", -1, "en_US:16:420:0:/base2.apk#1"),
            CatalogEntry("0:com.maps/.Main", "Maps", -1, "en_US:16:420:0:/maps.apk#2")
        )
        assertTrue(sameCatalogContent(Locale.US, base, Locale.US, equal))
        assertFalse(sameCatalogContent(Locale.US, base, Locale.US, renamed))
        assertFalse(sameCatalogContent(Locale.US, base, Locale.US, updatedVersion))
        assertFalse(sameCatalogContent(Locale.US, base, Locale.FRANCE, equal))
        assertFalse(sameCatalogContent(Locale.US, base, Locale.US, equal.reversed()))
    }
}
