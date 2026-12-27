package dev.vyu.launcher

import android.content.pm.ApplicationInfo
import java.util.Locale

// Classify the shortcuts already on Home. No usage history, package scans or network.
internal enum class Group(val label: Int) {
    Chat(R.string.group_chat), Social(R.string.group_social), Games(R.string.group_games),
    Media(R.string.group_media), Work(R.string.group_work), Daily(R.string.group_daily),
    Web(R.string.group_web), Files(R.string.group_files), Shop(R.string.group_shop),
    Tools(R.string.group_tools), More(R.string.group_more)
}

internal fun classify(name: String, category: Int): Group {
    val label = name.trim().lowercase(Locale.ROOT)
    return when (label) {
        "phone", "dialer", "contacts", "messages", "messenger", "whatsapp", "signal", "telegram",
        "viber", "discord", "meet", "duo", "skype", "facetime", "zoom", "chat" -> Group.Chat
        "instagram", "facebook", "facebook lite", "pinterest", "tiktok", "snapchat", "reddit",
        "threads", "x", "twitter", "linkedin" -> Group.Social
        "gaming hub", "game launcher", "play games", "riot mobile", "roblox", "free fire", "free fire max" -> Group.Games
        "gallery", "photos", "ar zone", "camera", "music", "yt music", "youtube music", "youtube",
        "netflix", "yt studio", "youtube studio", "voice recorder", "recorder", "spotify", "vlc",
        "radio", "video", "capcut", "lightroom", "google tv" -> Group.Media
        "drive", "gmail", "email", "outlook", "samsung notes", "notes", "keep notes", "keep",
        "docs", "sheets", "slides", "chatgpt", "gemini", "github", "slack", "notion", "teams" -> Group.Work
        "alarm clock", "clock", "weather", "calculator", "calendar", "reminder", "maps", "waze",
        "uber", "wallet", "health", "samsung health" -> Group.Daily
        "google", "chrome", "samsung internet", "internet", "firefox", "brave", "browser", "edge" -> Group.Web
        "files", "my files", "file manager", "downloads", "files by google", "onedrive", "dropbox" -> Group.Files
        "play store", "galaxy store", "store", "daraz", "amazon", "esewa", "paypal", "khalti", "google pay" -> Group.Shop
        "settings", "authy", "authenticator", "smart switch", "device care", "compass", "find hub",
        "sim toolkit", "tips", "smartthings", "flashlight" -> Group.Tools
        else -> when {
            "pdf" in label || "document scanner" in label -> Group.Files
            "qr" in label && "scan" in label -> Group.Tools
            category == ApplicationInfo.CATEGORY_GAME -> Group.Games
            category == ApplicationInfo.CATEGORY_SOCIAL -> Group.Social
            category == ApplicationInfo.CATEGORY_PRODUCTIVITY -> Group.Work
            category == ApplicationInfo.CATEGORY_MAPS -> Group.Daily
            category == ApplicationInfo.CATEGORY_NEWS -> Group.Web
            category == ApplicationInfo.CATEGORY_AUDIO || category == ApplicationInfo.CATEGORY_VIDEO ||
                category == ApplicationInfo.CATEGORY_IMAGE -> Group.Media
            else -> Group.More
        }
    }
}

// Synthetic IDs mark Vyu's own groups. Manual folders, renamed groups and
// groups with manually added members from a different category stay together.
internal class Organizer(
    private val home: Layout,
    private val groups: Map<String, Group>,
    private val title: (Group) -> String
) {
    private val grid = home.slots.drop(DOCK).filterNotNull()
    private fun isAutoTitle(name: String, base: String): Boolean {
        if (name == base) return true
        if (!name.startsWith("$base ")) return false
        val suffix = name.substring(base.length + 1)
        val number = suffix.toIntOrNull() ?: return false
        return number >= 2 && suffix == number.toString()
    }
    private val automatic = grid.filter { tile ->
        if (!tile.folder || tile.id != "#organized/" + tile.title) return@filter false
        val group = groups[tile.children.first()] ?: return@filter false
        tile.children.all { groups[it] == group } && isAutoTitle(tile.title, title(group))
    }.mapTo(HashSet(), Tile::id)
    private val fixed = grid.filter { it.id !in groups && it.id !in automatic }
    val choices = grid.flatMap { tile ->
        when (tile.id) {
            in automatic -> tile.children
            in groups -> listOf(tile.id)
            else -> emptyList()
        }
    }
    val initial = if (automatic.isEmpty()) emptyList()
        else grid.takeWhile { !it.folder }.filter { it.id in groups }.map { it.id }

    fun arrange(favorites: List<String>): Layout {
        val selected = favorites.filterTo(linkedSetOf()) { it in groups }
        selected.retainAll(choices.toHashSet())
        val buckets = choices.filterNot { it in selected }.groupBy { groups.getValue(it) }
        val singles = mutableListOf<Tile>()
        val folders = mutableListOf<Tile>()
        val used = fixed.mapTo(hashSetOf()) { it.title.lowercase(Locale.ROOT) }
        val occupied = (home.slots.take(DOCK).filterNotNull() + fixed).mapTo(hashSetOf(),Tile::id)
        for (key in Group.entries) {
            val ids = buckets[key] ?: continue
            if (ids.size == 1) {
                singles.add(Tile(ids.first()))
                continue
            }
            val base = title(key)
            var name = base
            var n = 2
            while ("#organized/$name" in occupied || !used.add(name.lowercase(Locale.ROOT))) {
                name = "$base ${n++}"
            }
            folders.add(Tile("#organized/$name", name, ids))
        }
        val slots = home.slots.take(DOCK) + selected.map { Tile(it) } + fixed + folders + singles
        return home.copy(slots = slots)
    }
}
