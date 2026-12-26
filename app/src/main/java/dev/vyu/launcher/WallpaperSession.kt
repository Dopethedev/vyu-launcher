package dev.vyu.launcher

import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

// Main thread only, scoped to this Home and viewport. While editing, pin the
// original for Cancel and optionally one previous preset for A/B comparisons.
// The active image is already held by Home. Bound additional CPU-side pixels
// (including both 1/8-scale buffers) even on unusually wide displays.
private class PreviewWalls(context: Context, size: IntSize) {
    private val walls = linkedMapOf<String, Wallpaper>()
    private val capacity: Int

    init {
        val lowRam = context.getSystemService(ActivityManager::class.java).isLowRamDevice
        val budget = (if (lowRam) 6L else 21L) * 1024 * 1024
        val bytes = (size.width.toLong() * size.height * 33 / 8).coerceAtLeast(1)
        capacity = 1 + (budget / bytes).coerceAtMost(2).toInt()
    }

    operator fun get(key: String) = walls[key]

    fun trim(saved: String, key: String, editing: Boolean) {
        // A temporary import must never be resurrected after switching away.
        // On Cancel keep the original just long enough to swap it back in.
        walls.entries.removeAll { (name, image) ->
            name != key && (!editing || (name != saved && image.isPhoto))
        }
    }

    fun publish(saved: String, key: String, ready: Wallpaper) {
        if (capacity == 1) return
        walls.remove(key)
        // A failed photo read shows a fallback and must be retried on return.
        val valid = !PhotoVault.accepts(key) || ready.isPhoto
        if (valid) walls[key] = ready
        val limit = capacity - if (valid) 0 else 1
        while (walls.size > limit) walls.remove(walls.keys.first { it != key && it != saved })
    }
}

@Composable
internal fun rememberWallpaper(
    model: Model, size: IntSize, saved: String, key: String, editing: Boolean
): State<Wallpaper?> {
    val context = LocalContext.current
    val memory = remember(model, size) { PreviewWalls(context, size) }
    // Done can commit an in-flight render. Let it finish without restarting.
    val committed by rememberUpdatedState(saved)
    SideEffect { memory.trim(saved, key, editing) }
    return produceState<Wallpaper?>(null, memory, key) {
        if (size.width <= 0 || size.height <= 0) return@produceState
        val ready = memory[key] ?: prepare(context, key, size.width, size.height)
        ensureActive()
        if (PhotoVault.accepts(key)) model.photoReadResult(key, ready.isPhoto)
        memory.publish(committed, key, ready)
        value = ready
    }
}

// Prime only the first collection while the editor rests. Interrupt as soon
// as the user starts a drag, changes pages or opens another surface.
@Composable
internal fun WarmThemeCards(ui: Session) {
    val group by remember(ui) {
        derivedStateOf {
            if (ui.editing && ui.panel == Panel.None && ui.drag == null && !ui.pager.isScrollInProgress) {
                Preset.entries.firstOrNull { it.wall == ui.home.look.wall }?.group ?: ThemeGroup.Heroes
            } else null
        }
    }
    val first = group ?: return
    LaunchedEffect(first) {
        delay(100)
        for (preset in Preset.entries) {
            if (preset.group == first && cachedThumbnail(preset) == null) thumbnail(ui.activity, preset)
        }
    }
}

@Composable
internal fun rememberThemeThumbnails(cards: List<Preset>): Map<Preset, ImageBitmap> {
    val context = LocalContext.current
    val images = remember(cards) {
        mutableStateMapOf<Preset, ImageBitmap>().apply {
            for (preset in cards) cachedThumbnail(preset)?.let { put(preset, it.asImageBitmap()) }
        }
    }
    LaunchedEffect(cards) {
        val missing = cards.filterNot { images.containsKey(it) }
        if (missing.isNotEmpty()) {
            val loaded = thumbnails(context, missing)
            ensureActive()
            images.putAll(loaded.mapValues { it.value.asImageBitmap() })
        }
        if (context.getSystemService(ActivityManager::class.java).isLowRamDevice) return@LaunchedEffect
        // Let the opening animation finish, then trickle in other groups.
        delay(450)
        for (preset in Preset.entries) {
            if (cachedThumbnail(preset) == null) {
                thumbnail(context, preset)
                delay(75)
            }
        }
    }
    return images
}
