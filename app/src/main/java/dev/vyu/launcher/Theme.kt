package dev.vyu.launcher

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

internal enum class ThemeGroup(val label: Int) {
    Heroes(R.string.heroes), Moods(R.string.moods), Classics(R.string.classics)
}

// A preset is a shortcut to existing preferences.
// An inactive tint hue, label size and accessibility options belong to the user.
internal enum class Preset(
    val wall: String, val label: Int, val finish: Finish, val opacity: Int,
    val accent: Color, val shade: Color, val hue: Int? = null,
    val group: ThemeGroup = ThemeGroup.Classics, @param:androidx.annotation.DrawableRes val art: Int = 0,
    val focusY: Float = .5f
) {
    Batman("batman", R.string.batman, Finish.Tinted, 28, Color(0xffffda79), Color(0xff101720),
        45, ThemeGroup.Heroes, R.drawable.art_batman, .67f),
    SpiderMan("spider_man", R.string.spider_man, Finish.Tinted, 32, Color(0xffff959b), Color(0xff1d0e1a),
        350, ThemeGroup.Heroes, R.drawable.art_spider_man, .67f),
    IronMan("iron_man", R.string.iron_man, Finish.Tinted, 23, Color(0xff90f4ff), Color(0xff210e12),
        186, ThemeGroup.Heroes, R.drawable.art_iron_man, .67f),
    Glacier("glacier", R.string.glacier, Finish.Clear, 18, Color(0xffa8dcff), Color(0xff031333),
        group=ThemeGroup.Moods, art=R.drawable.art_glacier, focusY=.72f),
    Bloom("bloom", R.string.bloom, Finish.Tinted, 36, Color(0xffffc5b2), Color(0xff091f18),
        28, ThemeGroup.Moods, R.drawable.art_bloom, .66f),
    Dusk("dusk", R.string.dusk, Finish.Tinted, 30, Color(0xffffadd7), Color(0xff220c28),
        321, ThemeGroup.Moods, R.drawable.art_dusk, .7f),
    Volt("volt", R.string.volt, Finish.Tinted, 34, Color(0xffd0ff42), Color(0xff10140e), 75),
    Orbit("orbit", R.string.orbit, Finish.Clear, 22, Color(0xff86e6ff), Color(0xff031528)),
    Tide("tide", R.string.tide, Finish.Default, 28, Color(0xffb4ebff), Color(0xff07122b)),
    Dawn("dawn", R.string.dawn, Finish.Dark, 38, Color(0xffffd3c1), Color(0xff24162e));

    fun applyTo(look: Look) = look.copy(wall=wall, style=finish, hue=hue ?: look.hue, opacity=opacity)
    fun matches(look: Look) = look.wall==wall && look.style==finish && look.opacity==opacity &&
        (hue==null || look.hue==hue)

    companion object {
        fun forWall(key: String) = entries.firstOrNull { it.wall==key } ?: Tide
    }
}

internal val LocalPalette = compositionLocalOf { Preset.Tide }
