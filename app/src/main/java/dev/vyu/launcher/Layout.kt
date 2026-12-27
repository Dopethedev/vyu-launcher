package dev.vyu.launcher

import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Locale
import java.util.UUID

const val CLOCK = "#clock"
const val DOCK = 4
private const val LAYOUT_VERSION = 6

// The saved slot sequence is independent of the available screen width.
fun gridColumns(widthDp: Int) = when {
    widthDp < 300 -> 3
    widthDp < 500 -> 4
    widthDp < 600 -> 5
    widthDp < 840 -> 6
    else -> 8
}
data class Tile(val id: String, val title: String = "", val children: List<String> = emptyList()) {
    val folder get() = children.isNotEmpty()
    fun contains(key: String) = id == key || key in children
}
enum class Finish { Default, Dark, Clear, Tinted }
data class Look(
    val style: Finish = Finish.Default, val hue: Int = 200, val large: Boolean = false,
    val wall: String = "tide", val reduced: Boolean = false, val opacity: Int = 28,
    val showStatus: Boolean = true, val chargeAnimation: Boolean = true,
    val protectPhotos: Boolean = true, val hideBeforeTyping: Boolean = false,
    val dragOnlyEditing: Boolean = false, val iconSet: String = ""
)

// The first four addresses always belong to the dock. Holes preserve explicit placements.
data class Layout(val slots: List<Tile?>, val look: Look = Look()) {
    val pagesSize get() = (slots.size - DOCK).coerceAtLeast(1)
    operator fun get(index: Int) = slots.getOrNull(index)
    internal fun rowOccupied(start:Int,columns:Int) = (0 until columns).any { this[start+it]!=null }
    fun find(id: String) = slots.indexOfFirst { it?.contains(id) == true }
    val placedIds by lazy(LazyThreadSafetyMode.NONE) {
        buildSet {
            for (item in slots) if (item != null) {
                add(item.id)
                addAll(item.children)
            }
        }
    }
    fun put(index: Int, value: Tile?): Layout {
        require(index in 0..65535)
        val result = slots.toMutableList()
        while (result.size <= index) result.add(null)
        result[index] = value
        while (result.size > DOCK && result.last() == null) result.removeAt(result.lastIndex)
        return copy(slots = result)
    }
    fun add(id: String): Layout {
        if (find(id) >= 0) return this
        return put((DOCK until slots.size).firstOrNull { this[it] == null } ?: maxOf(DOCK, slots.size),Tile(id))
    }
    fun remove(id: String): Layout {
        val i = find(id)
        val tile = this[i] ?: return this
        if (tile.id == id) return put(i,null)
        val rest = tile.children - id
        return put(i,if (rest.isEmpty()) null else tile.copy(children=rest))
    }
    // Remove one package in a single pass. A launcher package can expose many aliases.
    // Keep the dock fixed and skip only pages emptied by this removal. Explicit holes
    // and any previously blank pages are part of the user's layout.
    fun withoutPackage(pkg: String, capacity: Int): Layout {
        require(capacity > 0)
        fun matches(id: String): Boolean {
            if (id.startsWith("#")) return false
            val start = id.indexOf(':') + 1
            val end = start + pkg.length
            return id.startsWith(pkg, start) && (end == id.length || id[end] == '/')
        }
        // Unrelated removals are common. Avoid rebuilding each page in every
        // undo entry when this package never appeared in the layout.
        if (slots.none { it != null && (matches(it.id) || it.children.any(::matches)) }) return this
        fun prune(tile: Tile?): Tile? {
            if (tile == null || matches(tile.id)) return null
            if (!tile.folder) return tile
            val keep = tile.children.filterNot(::matches)
            return when (keep.size) {
                0 -> null
                tile.children.size -> tile
                else -> tile.copy(children = keep)
            }
        }
        val result = slots.take(DOCK).map(::prune).toMutableList()
        for (start in DOCK until slots.size step capacity) {
            val old = slots.subList(start, minOf(start + capacity, slots.size))
            val remaining = old.map(::prune)
            if (remaining.any { it != null } || old.all { it == null }) result.addAll(remaining)
        }
        if (result == slots) return this
        while (result.size > DOCK && result.last() == null) result.removeAt(result.lastIndex)
        return copy(slots=result)
    }

    fun move(id: String, to: Int, group: Boolean = false, name: String = ""): Layout {
        val from = find(id)
        val parent = this[from] ?: return this
        if (from == to || to < 0) return this
        val nested = parent.id != id
        val item = if (nested) Tile(id) else parent
        val target = this[to]
        if (group && target != null && !item.folder && !id.startsWith("#") &&
            (target.folder || !target.id.startsWith("#"))) {
            val folder = if (target.folder) target.copy(children=target.children + id)
            else Tile("#" + UUID.randomUUID(), name, listOf(target.id,id))
            return remove(id).put(to,folder)
        }
        if (!nested) return put(from,target).put(to,item)
        var next = remove(id).put(to,item)
        if (target != null) {
            val hole = (DOCK until next.slots.size).firstOrNull { next[it] == null } ?: next.slots.size
            next = next.put(hole,target)
        }
        return next
    }
    fun rename(id: String, name: String): Layout {
        val i = find(id)
        val tile = this[i] ?: return this
        return if (tile.id == id && tile.folder && name.isNotBlank()) put(i,tile.copy(title=name.trim().take(48))) else this
    }
    fun encode(out: DataOutputStream) = with(out) {
        // Keep the previous format for every layout that does not use a Studio finish.
        val studio = look.plate != null
        writeInt(if (studio) LAYOUT_VERSION else 5)
        writeInt(slots.size)
        for (tile in slots) {
            writeUTF(tile?.id.orEmpty())
            if (tile != null) {
                writeUTF(tile.title)
                writeInt(tile.children.size)
                tile.children.forEach(::writeUTF)
            }
        }
        writeUTF(look.style.name)
        writeInt(look.hue)
        writeBoolean(look.large)
        writeUTF(look.wall)
        writeBoolean(look.reduced)
        writeInt(look.opacity)
        if (studio) writeUTF(look.iconSet)
        writeBoolean(look.showStatus)
        writeBoolean(look.chargeAnimation)
        writeBoolean(look.protectPhotos)
        writeBoolean(look.hideBeforeTyping)
        writeBoolean(look.dragOnlyEditing)
    }
    companion object {
        // DataInputStream.readBoolean accepts any nonzero byte, masking corruption.
        private fun DataInputStream.readFlag() = readUnsignedByte().also { require(it <= 1) } == 1

        fun decode(input: DataInputStream): Layout = with(input) {
            val version = readInt()
            require(version in 1..LAYOUT_VERSION)
            val seen = HashSet<String>()
            var remaining = 65536
            fun checkId(id: String) {
                require(id.isNotBlank() && id.length <= 2048 && seen.add(id))
            }
            val slots = List(readInt().also { require(it in DOCK..65536) }) {
                val id = readUTF()
                if (id.isEmpty()) null else {
                    checkId(id)
                    val title = readUTF().also { require(it.length <= 256) }
                    val count = readInt()
                    require(count in 0..remaining && if (count == 0) (id == CLOCK || !id.startsWith("#")) else (id.startsWith("#") && id != CLOCK))
                    remaining -= count
                    Tile(id,title,List(count) {
                        readUTF().also { child ->
                            require(!child.startsWith("#"))
                            checkId(child)
                        }
                    })
                }
            }
            val defaults = Look()
            val look = if (version == 1) defaults else Look(
                style = Finish.valueOf(readUTF()),
                hue = readInt().coerceIn(0,360),
                large = readFlag(),
                wall = readUTF(),
                reduced = readFlag(),
                opacity = if (version >= 3) readInt().coerceIn(0,100) else defaults.opacity,
                iconSet = if (version >= 6) readUTF().also { name ->
                    require(Preset.entries.any { it.wall == name && it.plate != null })
                } else "",
                showStatus = if (version >= 4) readFlag() else defaults.showStatus,
                chargeAnimation = if (version >= 4) readFlag() else defaults.chargeAnimation,
                protectPhotos = if (version >= 5) readFlag() else defaults.protectPhotos,
                hideBeforeTyping = if (version >= 5) readFlag() else defaults.hideBeforeTyping,
                dragOnlyEditing = if (version >= 5) readFlag() else defaults.dragOnlyEditing
            )
            require(look.wall.length <= 128 && input.read() == -1)
            Layout(slots,look)
        }
    }
}

class History {
    private val prior = ArrayDeque<Layout>()
    fun record(before: Layout) {
        if (prior.size >= 12) prior.removeFirst()
        prior.addLast(before)
    }
    val canUndo get() = prior.isNotEmpty()
    fun undo() = prior.removeLastOrNull()
    fun clear() = prior.clear()

    // Rebase old edits on the same uninstall as Home. Skip entries whose
    // only difference was the removed app, including consecutive duplicates.
    internal fun removePackage(pkg: String, capacity: Int, current: Layout) {
        var newer = current
        for (i in prior.lastIndex downTo 0) {
            val kept = prior[i].withoutPackage(pkg, capacity)
            if (kept == newer) prior.removeAt(i)
            else {
                prior[i] = kept
                newer = kept
            }
        }
    }

    fun photoNames(): Set<String> = buildSet {
        for (entry in prior) if (entry.look.wall.startsWith("sky-")) add(entry.look.wall)
    }

    // Preserve placement and theme history without allowing an unrelated undo
    // to restore a forgotten photo or an old privacy setting.
    fun forgetPhotos() = updateLooks { saved ->
        if (saved.wall.startsWith("sky-")) saved.copy(wall = "tide") else saved
    }

    fun syncPreferences(look: Look) = updateLooks { saved ->
        saved.copy(protectPhotos = look.protectPhotos, hideBeforeTyping = look.hideBeforeTyping,
            dragOnlyEditing = look.dragOnlyEditing)
    }

    private inline fun updateLooks(update: (Look) -> Look) {
        for (i in prior.indices) {
            val entry = prior[i]
            val next = update(entry.look)
            if (next != entry.look) prior[i] = entry.copy(look = next)
        }
    }
}

// One immutable index per inventory and locale, shared by both search surfaces.
class SearchIndex<T>(private val items: List<T>, private val locale: Locale, name: (T) -> String) {
    private val labels = items.map { name(it).lowercase(locale) }
    fun ranked(query: String): List<T> {
        val q = query.trim().lowercase(locale)
        if (q.isEmpty()) return items
        val exact = ArrayList<T>()
        val prefix = ArrayList<T>()
        val part = ArrayList<T>()
        for (i in labels.indices) {
            val text = labels[i]
            when {
                text == q -> exact.add(items[i])
                text.startsWith(q) -> prefix.add(items[i])
                text.contains(q) -> part.add(items[i])
            }
        }
        exact.addAll(prefix)
        exact.addAll(part)
        return exact
    }
}
