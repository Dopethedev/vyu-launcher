package dev.vyu.launcher

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.yield
import java.lang.ref.WeakReference

// Scoped to one Home viewport and used on the main thread. The settled
// Library already uses the saved image and Home uses the current one.
// Index just those two images, including on low-RAM devices. Backdrop
// independently keeps the outgoing layer until the crossfade finishes.
internal class PreviewWalls {
    private val walls = mutableMapOf<String, Wallpaper>()
    // A quick reversal may target the image Home is still displaying while
    // the next decode runs, or the outgoing side of the current fade. Borrow
    // these images without pinning an extra full-size bitmap. Never index a
    // private photo or a fallback under an unreadable photo's key here.
    private var last: WeakReference<Wallpaper>? = null
    private var previous: WeakReference<Wallpaper>? = null

    operator fun get(key: String) = walls[key]

    fun livePreset(key: String): Wallpaper? =
        last?.get()?.takeIf { it.key == key } ?: previous?.get()?.takeIf { it.key == key }

    fun trim(saved: String, key: String, editing: Boolean) {
        if (!editing) {
            last = null
            previous = null
        }
        walls.keys.retainAll { it == key || (editing && it == saved) }
    }

    fun publish(saved: String, key: String, ready: Wallpaper) {
        // Never cache fallback pixels as a successfully imported photo.
        walls.keys.retainAll { it == saved }
        if (!PhotoVault.accepts(key) || ready.isPhoto) walls[key] = ready
        else walls.remove(key)
        if (key != saved && !ready.isPhoto && Preset.entries.any { it.wall == key } && last?.get() !== ready) {
            previous = last
            last = WeakReference(ready)
        }
    }
}

@Composable
internal fun rememberWallpaper(
    model: Model, size: IntSize, saved: String, key: String, editing: Boolean
): State<Wallpaper?> {
    val context = LocalContext.current.applicationContext
    val memory = remember(model, size) { PreviewWalls() }
    // Done can commit an in-flight render. Let it finish without restarting.
    val committed by rememberUpdatedState(saved)
    val cached = if (size.width > 0 && size.height > 0) {
        (memory[key] ?: memory.livePreset(key))?.takeIf { it.viewport == size }
    } else null
    val async = remember(model, size) { mutableStateOf<Wallpaper?>(null) }
    SideEffect {
        memory.trim(saved, key, editing)
        if (cached != null && cached !== async.value) {
            if (PhotoVault.accepts(key)) model.photoReadResult(key, cached.isPhoto)
            memory.publish(committed, key, cached)
            async.value = cached
        }
    }
    LaunchedEffect(memory, key) {
        if (size.width <= 0 || size.height <= 0) return@LaunchedEffect
        if (cached != null) {
            if (async.value !== cached) async.value = cached
            return@LaunchedEffect
        }
        val ready = prepare(context, key, size.width, size.height)
        if (!isActive) return@LaunchedEffect
        if (PhotoVault.accepts(key)) model.photoReadResult(key, ready.isPhoto)
        memory.publish(committed, key, ready)
        async.value = ready
    }
    return rememberUpdatedState(cached ?: async.value)
}

// Prime only the first collection while the editor rests. Interrupt as soon
// as the user starts a drag, changes pages or opens another surface.
@Composable
internal fun WarmThemeCards(ui: Session) {
    if (ui.editing) DisposableEffect(ui) {
        onDispose {
            val saved = ui.model.layout?.look?.wall
            retainCollection(Preset.entries.firstOrNull { it.wall == saved }?.group ?: ThemeGroup.Studio)
        }
    }
    val group by remember(ui) {
        derivedStateOf {
            if (ui.editing && ui.panel == Panel.None && ui.drag == null && !ui.pager.isScrollInProgress && ui.cuePage < 0) {
                Preset.entries.firstOrNull { it.wall == ui.home.look.wall }?.group ?: ThemeGroup.Studio
            } else null
        }
    }
    val first = group ?: return
    val appContext = ui.activity.applicationContext
    LaunchedEffect(first) {
        for (preset in Preset.entries) {
            if (preset.group == first && cachedThumbnail(preset) == null) thumbnail(appContext, preset)
        }
    }
}

@Composable
internal fun rememberThemeThumbnails(cards: List<Preset>): Map<Preset, ImageBitmap> {
    val context = LocalContext.current.applicationContext
    val images = remember(cards) {
        mutableStateMapOf<Preset, ImageBitmap>().apply {
            for (preset in cards) cachedThumbnail(preset)?.let { put(preset, it.asImageBitmap()) }
        }
    }
    // Load only the visible collection, even while the slot is being prepared.
    LaunchedEffect(cards) {
        val missing = cards.filterNot { images.containsKey(it) }
        for (preset in missing) {
            val bmp = thumbnail(context, preset)
            ensureActive()
            images[preset] = bmp.asImageBitmap()
            yield()
        }
    }
    return images
}
