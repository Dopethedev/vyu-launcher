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

    @Test fun secondPassRegroupsNumberedAutomaticFolderInsteadOfSpawningAnother() {
        val handmade = Tile("#old", "Chat", listOf("f", "g"))
        val groups = mapOf(
            "a" to Group.Chat, "b" to Group.Chat, "c" to Group.Chat,
            "f" to Group.Chat, "g" to Group.Chat,
            "m1" to Group.Media, "m2" to Group.Media
        )
        val home = Layout(dock + listOf(handmade, Tile("a"), Tile("b"), Tile("m1"), Tile("m2")))
        val first = plan(home, groups).arrange(emptyList())
        val chat2 = requireNotNull(first[first.find("a")])
        assertEquals("#organized/Chat 2", chat2.id)
        assertEquals("Chat 2", chat2.title)
        assertEquals(listOf("a", "b"), chat2.children)

        val withNew = first.add("c")
        val second = plan(withNew, groups)
        assertTrue(second.choices.containsAll(listOf("a", "b", "c")))
        assertFalse("f" in second.choices)
        assertTrue(second.initial.isEmpty())
        val arranged = second.arrange(second.initial)
        assertEquals(handmade, arranged[arranged.find("f")])
        val merged = requireNotNull(arranged[arranged.find("a")])
        assertEquals("#organized/Chat 2", merged.id)
        assertEquals("Chat 2", merged.title)
        assertEquals(listOf("a", "b", "c"), merged.children)
        assertFalse(arranged.slots.filterNotNull().any { it.title == "Chat 3" })
        assertEquals(ids(withNew), ids(arranged))

        val mixed = first.move("m1", first.find("a"), group = true)
        val mixedPlan = plan(mixed, groups)
        assertFalse("a" in mixedPlan.choices)
        assertFalse("m1" in mixedPlan.choices)
        val renamed = first.rename(chat2.id, "Talk")
        assertFalse("a" in plan(renamed, groups).choices)
    }

    @Test fun secondPassDoesNotPromoteSingletonsIntoFavoritesAndGroupsNewPeer() {
        val groups = mapOf(
            "fav" to Group.Work,
            "m1" to Group.Media, "m2" to Group.Media,
            "solo1" to Group.Tools, "solo2" to Group.Tools
        )
        val home = Layout(dock + listOf(Tile("fav"), Tile("m1"), Tile("m2"), Tile("solo1")))
        val first = plan(home, groups).arrange(listOf("fav"))
        assertEquals(Tile("fav"), first[DOCK])
        assertEquals(Tile("#organized/Media", "Media", listOf("m1", "m2")), first[DOCK + 1])
        assertEquals(Tile("solo1"), first[DOCK + 2])

        val again = plan(first, groups)
        assertEquals(listOf("fav"), again.initial)
        assertEquals(first, again.arrange(again.initial))

        val withPeer = first.add("solo2")
        val second = plan(withPeer, groups)
        assertEquals(listOf("fav"), second.initial)
        val arranged = second.arrange(second.initial)
        assertEquals(Tile("fav"), arranged[DOCK])
        val tools = requireNotNull(arranged[arranged.find("solo1")])
        assertTrue(tools.folder)
        assertEquals("Tools", tools.title)
        assertEquals(listOf("solo1", "solo2"), tools.children)
        assertEquals(ids(withPeer), ids(arranged))
    }
}
