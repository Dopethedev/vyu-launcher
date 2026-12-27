package dev.vyu.launcher

import android.app.Activity
import android.graphics.Rect as AndroidRect
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.input.pointer.*
import android.view.HapticFeedbackConstants
import kotlinx.coroutines.*

enum class Panel { None, Customize, Organize, Settings, Menu, Move, Search }
data class Hit(val id:String?,val coordinates:LayoutCoordinates,val slot:Int,val nested:Boolean=false,val icon:IconAnchor?=null) {
    fun contains(point:Offset) = coordinates.isAttached && coordinates.boundsInRoot().contains(point)
}

class IconAnchor {
    var position:LayoutCoordinates?=null
    val bounds get()=position?.takeIf { it.isAttached }?.boundsInWindow() ?: Rect.Zero
    val rootBounds get()=position?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero
}
data class Drag(val id:String,val point:Offset,val over:Int = -1,val grouping:Boolean=false)

@Stable
class Session(val model:Model,val activity:Activity,val scope:CoroutineScope,val pager:PagerState) {
    var pressed by mutableStateOf<String?>(null)
    var pressHint by mutableStateOf<Rect?>(null)
    var hintAlpha by mutableFloatStateOf(0f)
    // A cancelled press should not run a release spring throughout a swipe.
    var cancelledPress:String?=null
    var panel by mutableStateOf(Panel.None)
    // The sheet still owns pointer input during its dismissal animation.
    // The Home detector runs before the sheet's own clickable shield.
    internal var retainedPanel by mutableStateOf<Panel?>(null)
    var sheetSize by mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)
    var themePreview by mutableStateOf(false)
    var draft by mutableStateOf<Look?>(null)
    var folder by mutableStateOf<Tile?>(null)
    internal var retainedFolder by mutableStateOf<Tile?>(null)
    internal val folderClosing get() = folder==null && retainedFolder!=null
    var folderBounds by mutableStateOf(Rect.Zero)
    var returnSearch=false
    var menuId by mutableStateOf("")
    var editing by mutableStateOf(false)
    var cuePage by mutableIntStateOf(-1)
    var cuePhase by mutableFloatStateOf(0f)
    var drag by mutableStateOf<Drag?>(null)
    var undoVisible by mutableStateOf(false)
    var undoJob:Job? = null
    var columns by mutableIntStateOf(4)
    var capacity by mutableIntStateOf(24)
    var pages by mutableIntStateOf(1)
    var normalPages by mutableIntStateOf(1)
    var rtl by mutableStateOf(false)
    var reservedImePx by mutableIntStateOf(0)
    var category by mutableStateOf<String?>(null)
    var libraryQuery by mutableStateOf(false)
    var query by mutableStateOf("")
    var displayQuery by mutableStateOf("")
    private var search by mutableStateOf(Animatable(0f))
    var pulling by mutableStateOf(false)
    var pull by mutableFloatStateOf(0f)
    val progress get() = if (pulling) pull else search.value.coerceIn(0f,1f)
    val hits=mutableMapOf<String,Hit>()
    private var settling:Job? = null
    val home get()=model.layout!!
    // A slider can deliver its final value after Back or a second tap. Apply
    // deltas to the current draft only, never to the last composed snapshot.
    internal inline fun editDraft(change:(Look)->Look) {
        if(panel!=Panel.Customize || themePreview) return
        val current=draft ?: return
        draft=change(current)
    }
    fun go(page:Int) { scope.launch { pager.animateScrollToPage(page.coerceIn(0,pages),animationSpec=Design.page) } }
    fun change(next:Layout) {
        if (next == home) return
        model.save(next)
        folder=folder?.let { home[home.find(it.id)]?.takeIf(Tile::folder) }
        showUndo()
    }
    fun addShortcut(app:App) {
        if (!model.canPlace(app)) {
            model.message(R.string.unavailable)
            return
        }
        if (app.id in home.placedIds) return
        change(home.add(app.id))
        model.message(R.string.added)
    }
    fun applyArrangement(next:Layout?) {
        val original=home
        if(next==null) model.restoreArrangement() else model.organize(next)
        if(original==home) return
        editing=false
        leaveOverlays()
        pager.requestScrollToPage(0)
        showUndo()
    }
    private fun showUndo() {
        undoVisible=true
        undoJob?.cancel()
        undoJob=scope.launch { delay(4500); undoVisible=false }
    }
    fun undo() {
        model.undo()
        folder=null
        if (model.canUndo && !editing) showUndo()
        else {
            undoJob?.cancel()
            undoVisible=false
        }
    }
    fun popup(id:String) {
        returnSearch=panel==Panel.Search
        if (returnSearch) displayQuery=query
        menuId=id
        panel=Panel.Menu
    }
    fun launch(app:App,rect:Rect) {
        val b=AndroidRect(rect.left.toInt(),rect.top.toInt(),rect.right.toInt(),rect.bottom.toInt())
        model.apps.open(activity,app,b,model::refresh)
    }
    fun open(tile:Tile,rect:Rect,rootRect:Rect=rect) {
        if (tile.folder) {
            folderBounds=rootRect
            folder=tile
        } else if (tile.id==CLOCK || editing) popup(tile.id)
        else model.catalog.byId[tile.id]?.let { launch(it,rect) }
            ?: run { model.message(R.string.unavailable); model.refresh() }
    }
    // Pause can stop the frame clock mid-transition. Drop the old animation immediately
    // so returning to Home cannot reveal a previous search or refocus its keyboard.
    internal fun dismissSearchForPrivacy():Boolean {
        query=""
        displayQuery=""
        val fromResult=returnSearch || libraryQuery
        if(panel!=Panel.Search && !fromResult && !pulling && search.value==0f) return false
        settling?.cancel()
        settling=null
        if(panel==Panel.Search || (fromResult && (panel==Panel.Menu || panel==Panel.Move))) panel=Panel.None
        returnSearch=false
        libraryQuery=false
        pulling=false
        pull=0f
        search=Animatable(0f)
        return folder==null
    }
    fun search(open:Boolean,velocity:Float=0f) {
        val start=progress
        val speed=if(pulling) velocity else search.velocity
        settling?.cancel()
        settling=null
        returnSearch=false
        if (open) {
            if (panel!=Panel.Search) query=""
            displayQuery=query
            panel=Panel.Search
            editing=false
        } else {
            panel=Panel.None
            if (!pulling && start==0f) {
                if (!libraryQuery) {
                    query=""
                    displayQuery=""
                }
                return
            }
            if (!libraryQuery) displayQuery=query
        }
        settling=scope.launch {
            try {
                if (pulling) {
                    search.snapTo(start)
                    pulling=false
                }
                search.animateTo(if(open)1f else 0f,Design.search,speed.coerceIn(-8f,8f))
            } finally {
                if (!open && panel!=Panel.Search && !libraryQuery) {
                    query=""
                    displayQuery=""
                }
            }
        }
    }
    fun beginPull() {
        if (pulling) return
        pull=progress
        settling?.cancel()
        settling=null
        if (panel!=Panel.Search && !libraryQuery) {
            query=""
            displayQuery=""
        }
        pulling=true
    }
    fun back() {
        when {
            drag != null -> drag=null
            themePreview -> themePreview=false
            panel==Panel.Search || pulling -> search(false)
            panel!=Panel.None -> {
                panel=if(returnSearch) Panel.Search else Panel.None
                returnSearch=false
                draft=null
            }
            folder!=null -> folder=null
            folderClosing || retainedPanel!=null -> Unit
            category != null -> category=null
            libraryQuery -> { libraryQuery=false; query=""; displayQuery="" }
            editing -> editing=false
            pager.currentPage>0 -> go(0)
        }
    }
    fun home() {
        val resting=panel==Panel.None && !editing && folder==null && pager.currentPage<normalPages
        val beyond=pager.currentPage>=normalPages
        category=null; themePreview=false; draft=null; drag=null; folder=null; editing=false; libraryQuery=false
        search(false)
        if (resting || beyond) go(0)
    }
    fun leaveOverlays() {
        returnSearch=false
        category=null
        folder=null
        libraryQuery=false
        search(false)
    }
    // Resolve the live bounds only after excluding offscreen cells. During
    // a settling swipe either visible page can receive the next touch.
    fun hitAt(point:Offset, nested:Boolean, dropping:Boolean=false):Hit? {
        val page=pager.currentPage
        val settling=!dropping && pager.isScrollInProgress
        var empty:Hit?=null
        for(hit in hits.values) {
            if(hit.nested!=nested) continue
            if(hit.slot<0) {
                if(!dropping && hit.contains(point)) empty=hit
                continue
            }
            if(!nested && !settling && hit.slot>=DOCK && (hit.slot-DOCK)/capacity!=page) continue
            if(hit.contains(point)) return hit
        }
        return empty
    }
    fun target(point:Offset)=hitAt(point,nested=false,dropping=true)?.slot ?: -1

    fun drop() {
        val d=drag ?: return
        drag=null
        if (d.over<0) return
        val result=home.move(d.id,d.over,d.grouping,activity.getString(R.string.folder))
        if (result!=home) {
            activity.window.decorView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            change(result)
        }
    }
}

val LocalSession=staticCompositionLocalOf<Session> { error("No session") }

// A click can begin before Back and end after the owner has left. Abort
// that stream above the children, even before the exit shield is placed.
internal fun Modifier.guardOverlay(owner: Any, active: () -> Boolean) = pointerInput(owner) {
    awaitEachGesture {
        val first = awaitFirstDown(false, PointerEventPass.Initial)
        var cancelled = !active()
        if (cancelled) first.consume()
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (!active()) cancelled = true
            if (cancelled) event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

private suspend fun AwaitPointerEventScope.drainAndConsume() {
    while (currentEvent.changes.any { it.pressed }) {
        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

// Own the pointer above the pager. A page can leave composition while its shortcut is in flight.
fun Modifier.homeGestures(ui:Session) = pointerInput(ui) {
    awaitEachGesture {
        val first=awaitFirstDown(false,PointerEventPass.Initial)
        if(ui.panel!=Panel.None || ui.retainedPanel!=null || ui.folderClosing || ui.pager.currentPage>=ui.pages || ui.progress>0f)
            return@awaitEachGesture
        val nested=ui.folder!=null
        val hit=ui.hitAt(first.position,nested) ?: return@awaitEachGesture
        val id=hit.id
        val immediate=ui.editing && id!=null && (!nested || (ui.folder?.children?.size ?: 0)<=9)
        val slop=viewConfiguration.touchSlop
        var moving=false
        var held=false
        ui.cancelledPress=null
        var compression:Job?=null
        var drifting=false
        if(id!=null) {
            val key=if(nested) "nested:$id" else "slot:${hit.slot}"
            // Tint immediately in a separate draw layer. Only compress the
            // cached cell when the touch stays put. Clicks never wait for this.
            val bounds=hit.icon?.position?.takeIf { it.isAttached }?.boundsInRoot()
            if(!nested && !immediate && bounds!=null && !bounds.isEmpty) {
                ui.hintAlpha=.075f
                ui.pressHint=bounds
                compression=ui.scope.launch {
                    animate(.075f,.18f,animationSpec=tween(64,easing=LinearOutSlowInEasing)) { alpha,_ ->
                        ui.hintAlpha=alpha
                    }
                    if(!drifting) {
                        ui.pressHint=null
                        ui.pressed=key
                    }
                }
            } else ui.pressed=key
        }
        try {
            if (!immediate) {
                val cancelled=withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while(true) {
                        val e=awaitPointerEvent(PointerEventPass.Initial)
                        val pointer=e.changes.first()
                        val distance=(pointer.position-first.position).getDistance()
                        // A small drift may be the start of a swipe. Keep the lightweight
                        // tint, but avoid invalidating the full page to compress one cell.
                        if(distance>slop*.5f) drifting=true
                        if(e.changes.size!=1 || distance>slop) {
                            ui.cancelledPress=ui.pressed
                            break
                        }
                        if(!pointer.pressed) break
                    }
                    true
                }
                if(cancelled==true) return@awaitEachGesture
                if(ui.panel!=Panel.None || ui.retainedPanel!=null || ui.folderClosing || nested!=(ui.folder!=null)) {
                    compression?.cancel()
                    ui.pressHint=null
                    ui.pressed=null
                    drainAndConsume()
                    return@awaitEachGesture
                }
                held=true
                ui.activity.window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                if (id==null) ui.editing=true
                else if (!ui.editing && ui.home.look.dragOnlyEditing) {
                    compression?.cancel()
                    ui.pressHint=null
                    ui.pressed=null
                    ui.popup(id)
                    drainAndConsume()
                    return@awaitEachGesture
                }
            }
            while(true) {
                val event=awaitPointerEvent(PointerEventPass.Initial)
                val p=event.changes.first()
                if (event.changes.size>1 || p.id!=first.id || (moving && ui.drag==null)) {
                    if (held || moving) {
                        if (moving) ui.drag=null
                        event.changes.forEach { it.consume() }
                        drainAndConsume()
                    }
                    break
                }
                if (id!=null && !moving && p.pressed && (p.position-first.position).getDistance()>slop) {
                    compression?.cancel()
                    ui.pressHint=null
                    ui.pressed=null
                    moving=true
                    ui.editing=true
                    ui.folder=null
                }
                if (held || moving) p.consume()
                if (!p.pressed) {
                    if (moving) {
                        val destination=ui.target(p.position)
                        ui.drag=ui.drag?.let { it.copy(over=destination,grouping=it.grouping && it.over==destination) }
                        ui.drop()
                    }
                    else if (held && id!=null) ui.popup(id)
                    break
                }
                if (moving && id!=null) {
                    val over=ui.target(p.position)
                    ui.drag=Drag(id,p.position,over,ui.drag?.let { it.grouping && it.over==over }==true)
                }
            }
        } finally {
            compression?.cancel()
            ui.pressHint=null
            ui.pressed=null
            if(moving) ui.drag=null
        }
    }
}

// A pager consumes the down that interrupts a fling, so ordinary clickable misses
// that tap. Take only a short single-pointer up that still hits the original cell.
@Composable
fun Modifier.settlingTap(pager:PagerState,id:String,action:()->Unit):Modifier {
    val current by rememberUpdatedState(action)
    return pointerInput(pager,id) {
        awaitEachGesture {
            val first=awaitFirstDown(false,PointerEventPass.Initial)
            if(!pager.isScrollInProgress) return@awaitEachGesture
            val page=pager.currentPage
            val stable=pager.targetPage==page && kotlin.math.abs(pager.currentPageOffsetFraction)<.085f
            while(true) {
                val event=awaitPointerEvent(PointerEventPass.Initial)
                val p=event.changes.singleOrNull() ?: break
                if(p.id!=first.id || p.isConsumed ||
                    (p.position-first.position).getDistance()>viewConfiguration.touchSlop ||
                    p.uptimeMillis-first.uptimeMillis>=viewConfiguration.longPressTimeoutMillis) break
                if(!p.pressed) {
                    if(p.position.x in 0f..size.width.toFloat() && p.position.y in 0f..size.height.toFloat()) {
                        p.consume()
                        if(stable && pager.currentPage==page) current()
                    }
                    break
                }
            }
        }
    }
}
