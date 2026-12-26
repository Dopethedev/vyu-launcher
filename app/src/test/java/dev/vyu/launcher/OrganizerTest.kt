package dev.vyu.launcher

import android.content.pm.ApplicationInfo
import org.junit.Assert.*
import org.junit.Test

class OrganizerTest {
    private val dock = listOf(Tile("tel"), null, Tile("#d", "Dock", listOf("camera","photos")), Tile("web"))
    private fun plan(home: Layout, groups: Map<String, Group>) = Organizer(home, groups) { it.name }
    private fun ids(home: Layout) = home.slots.filterNotNull().flatMap {
        if (it.folder) it.children else listOf(it.id)
    }.sorted()

    @Test fun keepsFavoriteOrderDockClockAndHandmadeFolders() {
        val fixed = Tile("#old", "Chat", listOf("f","g"))
        val groups = "abcdefgh".associate { it.toString() to Group.Chat } + ("tel" to Group.Chat)
        val home = Layout(dock + listOf(Tile(CLOCK),null,Tile("b"),Tile("c"),Tile("a"),
            fixed, Tile("e"), Tile("offline")), Look(wall="volt"))
        val arranged = plan(home,groups).arrange(listOf("e","b","tel","e","f","h"))
        assertEquals(home.look,arranged.look)
        assertEquals(dock,arranged.slots.take(DOCK))
        assertEquals(listOf(Tile("e"),Tile("b")),arranged.slots.drop(DOCK).take(2))
        assertEquals(ids(home),ids(arranged))
        assertTrue(arranged.slots.containsAll(listOf(fixed,Tile(CLOCK),Tile("offline"))))
        assertEquals("Chat 2",arranged.slots.last()!!.title)
        assertEquals(listOf("c","a"),arranged.slots.last()!!.children)
    }

    @Test fun secondPassDoesNotSplitARenamedFolderOrReorderFavorites() {
        val groups = mapOf("a" to Group.Media,"b" to Group.Media,"c" to Group.Work,
            "d" to Group.Work,"e" to Group.More,"f" to Group.More)
        val home = Layout(dock + groups.keys.map { Tile(it) })
        val first = plan(home,groups).arrange(listOf("f","e"))
        val again = plan(first,groups)
        assertEquals(listOf("f","e"),again.initial)
        assertEquals(first,again.arrange(again.initial))
        val renamed = first.rename(first[first.find("a")]!!.id,"Studio")
        val changed = plan(renamed,groups).arrange(listOf("d","a"))
        assertEquals(renamed[renamed.find("a")], changed[changed.find("a")])
        assertEquals(Tile("d"),changed[DOCK])
        assertTrue(changed.slots.contains(Tile("c")))
        assertEquals(ids(home),ids(changed))
    }

    @Test fun bigInventoryPreservesOverflowUnknownEntriesAndHolesInDock() {
        val groups = (0..209).associate { "app$it" to Group.entries[it%Group.entries.size] }
        val home = Layout(dock + groups.keys.map { Tile(it) })
        val result = plan(home,groups).arrange(groups.keys.take(10))
        assertEquals(ids(home),ids(result))
        assertEquals(10+Group.entries.size,result.pagesSize)
        assertTrue(result.slots.drop(DOCK+10).all { it!!.children.size > 9 })
        assertEquals(home, result.restoringSlotsOf(home))
        assertNull(result.remove("app2").restoringSlotsOf(home))
        assertEquals(dock,result.slots.take(DOCK))
    }

    @Test fun classifiesByLabelThenByPlatformCategory() {
        assertEquals(Group.Daily,classify("\u00a0Alarm Clock ",-1))
        assertEquals(Group.Files,classify("PDF Scanner Pro",-1))
        assertEquals(Group.Tools,classify("Free QR Code Scanner",-1))
        assertEquals(Group.Work,classify("Gmail",ApplicationInfo.CATEGORY_SOCIAL))
        assertEquals(Group.Games,classify("Space Quest",ApplicationInfo.CATEGORY_GAME))
        assertEquals(Group.More,classify("Uncategorized",-1))
    }
}
