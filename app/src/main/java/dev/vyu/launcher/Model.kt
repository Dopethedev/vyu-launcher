package dev.vyu.launcher

import android.app.Application
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.UserHandle
import android.provider.MediaStore
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.io.*

// Folder IDs can change during organization. The underlying shortcuts (including
// the clock) must appear exactly once in each layout. Compare with Home, not the
// catalog, so an old snapshot can never re-add a deliberately removed shortcut.
internal fun Layout.restoringSlotsOf(previous: Layout?): Layout? {
    if (previous == null || previous.slots == slots) return null
    fun Layout.allShortcuts(test: (String) -> Boolean) = slots.all { tile ->
        tile == null || if (tile.folder) tile.children.all(test) else test(tile.id)
    }
    val remaining = HashSet<String>()
    if (!allShortcuts(remaining::add) || !previous.allShortcuts(remaining::remove) || remaining.isNotEmpty()) return null
    return copy(slots = previous.slots)
}

// Explicit removals can arrive before the disk read or first inventory is
// ready. Missing results from a scan alone never imply an uninstall.
internal class HomeUpdates {
    private val removed = linkedSetOf<String>()
    // Search and menu rows can survive briefly until the package rescan.
    // Keep their Add actions invalid even after reconciling the layout.
    private val uninstalled = mutableSetOf<String>()
    fun canPlace(pkg: String) = pkg !in uninstalled
    fun installed(pkg: String) { uninstalled -= pkg }
    private var placeholder: Layout? = null

    fun empty(recovering: Boolean): Layout = Layout(List(DOCK) { null }).also {
        placeholder = it.takeUnless { recovering }
    }

    fun awaitingSeed(home: Layout?) = home != null && placeholder === home
    fun remove(pkg: String) { removed += pkg; uninstalled += pkg }

    fun reconcile(home: Layout, before: Layout?, history: History, capacity: Int): Pair<Layout, Layout?> {
        var current = home
        var snapshot = before
        for (pkg in removed) {
            current = current.withoutPackage(pkg, capacity)
            snapshot = snapshot?.withoutPackage(pkg, capacity)
            history.removePackage(pkg, capacity, current)
        }
        removed.clear()
        placeholder = null
        return current to snapshot
    }
}

// Accessed only on storageDispatcher. Never sweep a second time while another
// Home or preview task could own a live draft or an undo entry.
private var coldStart = true
// Main thread only. When Android overlaps a Home/preview handoff, keep
// the other model's undo stack intact and defer pruning to a cold start.
private var activeModels = 0

class Model(private val context: Application): AndroidViewModel(context), ComponentCallbacks2 {
    val apps = Apps(context)
    val inventory get() = catalog.list
    var catalog by mutableStateOf(Catalog(emptyList(),java.util.Locale.getDefault()))
        private set
    var layout by mutableStateOf<Layout?>(null)
        private set
    var canUndo by mutableStateOf(false)
        private set
    private val store = HomeStore(context.filesDir)
    private val writer = CoroutineScope(storageDispatcher)
    private val vault = PhotoVault(context)
    var removingPhotos by mutableStateOf(false)
        private set
    var copyRevision by mutableIntStateOf(0)
        private set
    var migrationFailed by mutableStateOf(false)
        private set
    var recovering by mutableStateOf(false)
        private set
    private var beforeOrganization by mutableStateOf<Layout?>(null)
    private val restoration by derivedStateOf {
        if (recovering) null else layout?.restoringSlotsOf(beforeOrganization)
    }
    val canRestoreArrangement get() = restoration != null
    private val history = History()
    private val updates = HomeUpdates()
    var pageCapacity=24
    private var scan: Job? = null
    private var batch: Job? = null
    private val pending = mutableSetOf<String>()
    private var density = context.resources.configuration.densityDpi
    private var lastScan=0L
    private var locale=java.util.Locale.getDefault()
    private var nightMode=context.resources.configuration.uiMode
    // Live package callbacks handle installs. Avoid a complete package scan on every warm return.
    fun resumed() {
        val changed=locale!=java.util.Locale.getDefault() || nightMode!=context.resources.configuration.uiMode || density!=context.resources.configuration.densityDpi
        if(changed) apps.trim(true)
        if(changed || scan?.isActive!=true && android.os.SystemClock.elapsedRealtime()-lastScan>=30_000L) refresh()
    }
    override fun onConfigurationChanged(newConfig: Configuration) { resumed() }
    // Older Android versions can signal pressure while Home is still visible.
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            val critical = level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
            apps.trim(critical)
            trimThumbnails(critical)
        }
    }
    @Deprecated("Legacy callback")
    override fun onLowMemory() { apps.trim(true); trimThumbnails(true) }

    private fun changed(pkg: String, user: UserHandle) {
        if (user != apps.user) return
        apps.changed(pkg)
        pending += pkg
        if (batch?.isActive == true) return
        batch = viewModelScope.launch {
            delay(80)
            // Do not cancel an initial load or lose an event racing another batch.
            while (pending.isNotEmpty()) {
                val active = scan
                active?.join()
                // A refresh can replace the job while we are suspended. Wait
                // for its full result before merging a partial catalog.
                if (scan !== active) continue
                val packages = pending.toSet()
                pending.clear()
                val full = layout == null || updates.awaitingSeed(layout) || packages.size > 8
                if (packages.isNotEmpty()) startScan(if (full) null else packages)
            }
        }
    }
    private val callback = object: LauncherApps.Callback() {
        override fun onPackageAdded(pkg: String, user: UserHandle) {
            if (user != apps.user) return
            updates.installed(pkg)
            changed(pkg,user)
        }
        override fun onPackageChanged(pkg: String, user: UserHandle) = changed(pkg,user)
        override fun onPackageRemoved(pkg: String, user: UserHandle) {
            if (user != apps.user) return
            updates.remove(pkg)
            layout?.takeUnless(updates::awaitingSeed)?.let { publish(it) }
            changed(pkg,user)
        }
        override fun onPackagesAvailable(pkgs: Array<out String>, user: UserHandle, replacing: Boolean) =
            pkgs.forEach { changed(it,user) }
        override fun onPackagesUnavailable(pkgs: Array<out String>, user: UserHandle, replacing: Boolean) =
            pkgs.forEach { changed(it,user) }
    }

    init {
        activeModels++
        context.registerComponentCallbacks(this)
        apps.launcher.registerCallback(callback)
        refresh()
    }

    internal fun canPlace(app: App) =
        catalog.byId[app.id] == app && updates.canPlace(app.component.packageName)

    fun message(id: Int) = Toast.makeText(context,id,Toast.LENGTH_SHORT).show()
    fun refresh() {
        scan?.cancel()
        startScan(null)
    }
    private fun startScan(packages: Set<String>?) {
        scan = viewModelScope.launch {
            val result = try { apps.list(inventory,packages) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: RuntimeException) {
                message(R.string.unavailable)
                if (layout == null) load(emptyList())
                return@launch
            }
            if (packages == null) {
                lastScan=android.os.SystemClock.elapsedRealtime()
                locale=java.util.Locale.getDefault()
                nightMode=context.resources.configuration.uiMode
                density=context.resources.configuration.densityDpi
            }
            catalog=result
            if (layout == null) load(result.list)
            else if (packages == null && updates.awaitingSeed(layout) && result.list.isNotEmpty()) {
                val seeded = withContext(Dispatchers.IO) { seed(result.list) }
                // A user edit (even followed by Undo) takes precedence over
                // the fallback if it happened while dock resolution ran.
                if (updates.awaitingSeed(layout)) publish(seeded, seed = true)
            }
        }
    }

    private suspend fun load(all: List<App>) {
        val (restored, previous) = withContext(storageDispatcher) {
            val saved = store.restore()
            if (coldStart) {
                coldStart=false
                runCatching {
                    vault.clearTemps()
                    if (saved != null && !store.recovering && !store.hasRecoveryFile) {
                        val keep = saved.look.wall
                        // Old history is in memory only. Stale drafts and expired
                        // undo copies need no 24-hour grace period on cold start.
                        if (PhotoVault.accepts(keep) || Preset.entries.any { it.wall==keep }) {
                            for (name in vault.entries()) if (name != keep) vault.delete(name)
                        }
                    }
                }
            }
            saved to store.savedArrangement
        }
        beforeOrganization = previous
        recovering=store.recovering
        if (recovering) message(R.string.read_failed)
        if (restored != null) {
            publish(restored)
        } else if (all.isNotEmpty()) publish(withContext(Dispatchers.IO) { seed(all) }, seed = true)
        else layout = updates.empty(recovering)
    }

    private fun publish(home: Layout, seed: Boolean = false) {
        val before = beforeOrganization
        val (current, snapshot) = updates.reconcile(home, before, history, pageCapacity)
        beforeOrganization = snapshot
        layout = current
        canUndo = history.canUndo
        // Automatic reconciliation must never replace a recovery file.
        if (!recovering && (seed || current !== home || snapshot !== before)) queueWrite(current)
    }
    internal fun privacy(look: Look) {
        val previous = layout ?: return
        val next = previous.look.copy(protectPhotos=look.protectPhotos,
            hideBeforeTyping=look.hideBeforeTyping, dragOnlyEditing=look.dragOnlyEditing)
        history.syncPreferences(next)
        save(previous.copy(look=next),undoable=false)
    }

    internal suspend fun copies(): Set<String>? = withContext(storageDispatcher) {
        runCatching { vault.entries() }.getOrNull()
    }

    // Only newly created, unsaved draft tokens can enter here. Never delete
    // a selected wallpaper merely because the customization sheet disappeared.
    internal fun discardDraft(name: String) {
        if (!PhotoVault.accepts(name) || layout?.look?.wall==name || name in history.photoNames()) return
        writer.launch {
            val result=runCatching { vault.delete(name) }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                copyRevision++
                if (!result) message(R.string.remove_failed)
            }
        }
    }

    // Only consider previously committed tokens, never other drafts or imports.
    // This runs after the queued save and leaves files alone on write failure.
    private fun pruneExpired(remembered: Set<String>) {
        val saved=layout ?: return
        if (remembered.isEmpty() || activeModels!=1 || recovering || removingPhotos) return
        val expired=(remembered - saved.look.wall - history.photoNames()).filter(PhotoVault::accepts)
        if (expired.isEmpty()) return
        writer.launch {
            if (!runCatching { !store.hasRecoveryFile && store.confirms(saved) }.getOrDefault(false)) return@launch
            var complete=true
            for (name in expired) if (!runCatching { vault.delete(name) }.getOrDefault(false)) complete=false
            withContext(Dispatchers.Main) {
                copyRevision++
                if (!complete) message(R.string.remove_failed)
            }
        }
    }

    internal fun erasePhotos(names: Set<String>) {
        val current=layout ?: return
        if (removingPhotos || recovering || names.any { !PhotoVault.accepts(it) }) return
        val reset=current.look.wall.startsWith("sky-")
        val replacement=if (reset) current.copy(look=current.look.copy(wall="tide")) else current
        val previous=beforeOrganization
        val erase=names + history.photoNames().filter(PhotoVault::accepts) +
            listOfNotNull(current.look.wall.takeIf(PhotoVault::accepts))
        removingPhotos=true
        history.forgetPhotos()
        layout=replacement
        writer.launch {
            val complete=runCatching {
                store.write(replacement,previous)
                check(store.confirms(replacement))
                var success=true
                for (name in erase) if (!vault.delete(name)) success=false
                success && vault.entries().intersect(erase).isEmpty()
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                removingPhotos=false
                copyRevision++
                if (complete) migrationFailed=false
                message(if (complete) R.string.removed_private else R.string.remove_failed)
            }
        }
    }

    internal fun photoReadResult(name: String, succeeded: Boolean) {
        if (layout?.look?.wall==name) {
            migrationFailed=!succeeded
            if (!succeeded) message(R.string.photo_failed)
        }
    }

    private fun seed(all: List<App>): Layout {
        val unused = all.toMutableList()
        val intents = listOf(
            Intent(Intent.ACTION_DIAL,Uri.parse("tel:")),
            Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW,Uri.parse("https://example.org")),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        )
        val dock = intents.map { intent ->
            val pm = context.packageManager
            val packages = try {
                listOfNotNull(intent.resolveActivity(pm)?.packageName) +
                    pm.queryIntentActivities(intent,0).map { it.activityInfo.packageName }
            } catch (_: RuntimeException) {
                // A device policy may reject one optional handler query.
                // Preserve all other preferred slots and use the normal fallback.
                emptyList()
            }
            packages.firstNotNullOfOrNull { pkg -> unused.find { it.component.packageName == pkg } }
                ?.also { unused.remove(it) }
        }.map { (it ?: unused.removeFirstOrNull())?.let { app -> Tile(app.id) } }
        return Layout(dock + unused.map { Tile(it.id) })
    }
    fun organize(next: Layout) {
        val current = layout ?: return
        if (recovering || current.slots.take(DOCK) != next.slots.take(DOCK)) return
        val grouped = current.restoringSlotsOf(next) ?: return
        beforeOrganization = Layout(current.slots)
        save(grouped)
    }
    fun restoreArrangement() {
        restoration?.let { save(it) }
    }
    fun save(next: Layout, undoable: Boolean = true) {
        if (layout == next) return
        val edited = if (updates.awaitingSeed(layout))
            updates.reconcile(next, null, history, pageCapacity).first else next
        if (edited !== next && edited == layout) return
        val remembered=history.photoNames().let { prior ->
            val selected=layout?.look?.wall
            if (selected!=null && selected!=edited.look.wall && PhotoVault.accepts(selected)) prior + selected else prior
        }
        layout?.takeIf { undoable }?.let { history.record(it); canUndo = true }
        if (layout?.look?.wall != edited.look.wall) migrationFailed=false
        layout = edited
        queueWrite(edited)
        pruneExpired(remembered)
    }

    private fun queueWrite(next: Layout) {
        // Queued commits outlive the preview activity, in submission order.
        val previous = beforeOrganization
        writer.launch {
            try { store.write(next, previous) }
            catch (_: Exception) { withContext(Dispatchers.Main) { message(R.string.save_failed) } }
        }
    }
    fun undo() {
        history.undo()?.let { save(it,false) }
        canUndo = history.canUndo
    }
    override fun onCleared() {
        activeModels--
        apps.launcher.unregisterCallback(callback)
        context.unregisterComponentCallbacks(this)
    }
}
