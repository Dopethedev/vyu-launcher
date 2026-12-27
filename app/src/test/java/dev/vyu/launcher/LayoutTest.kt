package dev.vyu.launcher

import java.util.Locale
import java.io.*
import org.junit.Assert.*
import org.junit.Test

class LayoutTest {
    private val home = Layout(listOf("a","b","c","d","e","f","g").map(::Tile))

    @Test fun rowCacheRespectsHolesAndPageBoundaries() {
        val layout=home.put(DOCK+10,Tile(CLOCK))
        assertTrue(layout.rowOccupied(DOCK,5))
        assertFalse(layout.rowOccupied(DOCK+5,5))
        assertTrue(layout.rowOccupied(DOCK+10,5))
        assertFalse(layout.rowOccupied(DOCK+15,5))
        assertTrue(layout.put(DOCK+9,Tile("last")).rowOccupied(DOCK+5,5))
        assertFalse(layout.remove(CLOCK).rowOccupied(DOCK+10,5))
    }

    @Test fun search() {
        val list = listOf("Maps","My Map","Map","Mail")
        assertEquals(listOf("Map","Maps","My Map"), SearchIndex(list,Locale.US) { it }.ranked(" map "))
        assertEquals(listOf("I"),SearchIndex(listOf("I","i"),Locale.forLanguageTag("tr")) { it }.ranked("ı"))
        assertEquals(list, SearchIndex(list,Locale.US) { it }.ranked(""))
    }

    @Test fun swapAndPages() {
        val change = home.move("e",0)
        assertEquals(0,change.find("e"))
        assertEquals(4,change.find("a"))
        assertEquals(home,change.move("a",0))
        assertEquals(4,home.remove("e").add("x").find("x"))
        assertEquals(7,home.add("x").find("x"))
        assertEquals(home,home.add("a"))
        assertEquals(42,home.move("a",42).find("a"))
    }

    @Test fun folderAndDisplacement() {
        val group = home.move("f",4,true,"Apps").move("g",4,true)
        val renamed = group.rename(group[4]!!.id,"Tools")
        assertEquals("Tools",renamed[4]!!.title)
        assertEquals(listOf("e","f","g"),renamed[4]!!.children)
        val moved = renamed.move("f",0).move("e",11).move("g",12)
        assertEquals(0,moved.find("f"))
        assertNull(moved[4])
        assertEquals(home.slots.filterNotNull().toSet(),moved.slots.filterNotNull().toSet())
    }

    @Test fun serializationAndUndo() {
        val layout = home.move("g",0,true,"工具").copy(look=Look(Finish.Tinted,87,true,"night",true))
        val bytes = ByteArrayOutputStream()
        layout.encode(DataOutputStream(bytes))
        assertEquals(layout, Layout.decode(DataInputStream(bytes.toByteArray().inputStream())))
        val undo = History()
        undo.record(home)
        assertEquals(home,undo.undo())
        assertNull(undo.undo())
    }

    @Test fun migrateFirstFormat() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { data ->
            data.writeInt(1)
            data.writeInt(5)
            repeat(4) { data.writeUTF("") }
            data.writeUTF("x")
            data.writeUTF("")
            data.writeInt(0)
        }
        val layout = Layout.decode(DataInputStream(bytes.toByteArray().inputStream()))
        assertEquals(4,layout.find("x"))
        assertEquals(Look(),layout.look)
    }
}
