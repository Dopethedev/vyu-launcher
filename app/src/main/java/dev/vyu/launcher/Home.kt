package dev.vyu.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.*

@Composable
fun Home(model:Model,layout:Layout,homeSequence:Int,fromHome:Boolean) {
    val activity=requireNotNull(androidx.activity.compose.LocalActivity.current)
    val density=LocalDensity.current
    val scope=rememberCoroutineScope()
    val insets=WindowInsets.systemBars.union(WindowInsets.displayCutout)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val size=IntSize(constraints.maxWidth,constraints.maxHeight)
        val height=maxHeight-with(density){ (insets.getTop(this)+insets.getBottom(this)).toDp() }
        val compact=height<540.dp
        val tray=if(compact) 72.dp else Design.tray
        val rowHeight=with(density) { (68.dp+Design.caption.toDp()*1.5f).coerceAtLeast(88.dp) }
        val rows=((height-tray-82.dp)/rowHeight).toInt().coerceIn(1,6)
        val usableWidth=maxWidth-with(density) {
            (insets.getLeft(this,LocalLayoutDirection.current)+insets.getRight(this,LocalLayoutDirection.current)).toDp()
        }
        val columns=gridColumns(usableWidth.value.toInt())
        val capacity=rows*columns
        val normalPages=(layout.pagesSize+capacity-1)/capacity
        var extra by remember { mutableStateOf(false) }
        val pages=normalPages+if(extra)1 else 0
        val pager=rememberPagerState { pages+1 }
        val ui=remember { Session(model,activity,scope,pager) }
        SearchPrivacy(ui)
        EditCue(ui)
        WarmThemeCards(ui)
        val dragging by remember { derivedStateOf { ui.drag!=null } }
        var prevPages by remember { mutableIntStateOf(pages) }
        var onLibrary by remember { mutableStateOf(false) }
        LaunchedEffect(dragging) {
            extra=dragging
        }
        LaunchedEffect(pager,pages) {
            snapshotFlow { pager.settledPage to pager.isScrollInProgress }.collect { (settled,scrolling) ->
                if(!scrolling && pages==prevPages) onLibrary=settled>=pages
            }
        }
        LaunchedEffect(pages,normalPages,dragging) {
            if(pages!=prevPages) {
                val wasLibrary=if(pages>prevPages) pager.currentPage==prevPages else onLibrary
                if(wasLibrary) {
                    pager.scrollToPage(pages)
                    onLibrary=true
                } else if(!dragging && pager.currentPage>=normalPages) {
                    pager.scrollToPage((normalPages-1).coerceAtLeast(0))
                    onLibrary=false
                }
                prevPages=pages
            } else if(!dragging && !onLibrary && pager.currentPage>=normalPages && pager.currentPage<pages) {
                pager.scrollToPage((normalPages-1).coerceAtLeast(0))
            }
        }
        val isRtl=LocalLayoutDirection.current==LayoutDirection.Rtl
        SideEffect {
            ui.columns=columns
            ui.capacity=capacity
            model.pageCapacity=capacity
            ui.pages=pages
            ui.normalPages=normalPages
            ui.rtl=isRtl
        }
        val requested=ui.draft ?: layout.look
        val inventory=model.catalog.byId
        val guard = remember(activity) { ScreenGuard(activity.window) }
        ProtectWindow(guard,requested.protectPhotos && PhotoVault.accepts(requested.wall))
        val wall by rememberWallpaper(model,size,layout.look.wall,requested.wall,ui.draft!=null)
        val wallReady=wall!=null
        LaunchedEffect(wallReady) {
            if(wallReady) {
                delay(600)
                warmShadersIfCold(activity.applicationContext,wall?.lens)
            }
        }
        LaunchedEffect(layout.look.wall,wall) {
            val current=wall
            if(PhotoVault.accepts(layout.look.wall) && current?.key==layout.look.wall &&
                !current.isPhoto && !model.migrationFailed) {
                model.photoReadResult(layout.look.wall,false)
            }
        }
        // Selection feedback in the sheet is immediate. Publish one coordinated
        // change to the glass, icons and background once its image is ready.
        var displayed by remember { mutableStateOf(requested) }
        val waiting=wall!=null && wall?.key!=requested.wall
        val look=if(waiting) displayed else requested
        if(!waiting) SideEffect { displayed=requested }
        var lastHome by remember { mutableIntStateOf(homeSequence) }
        LaunchedEffect(homeSequence) {
            if(lastHome!=homeSequence) { ui.home(); lastHome=homeSequence }
        }
        // Catalog callbacks can replace a folder or remove its final child mid-animation.
        LaunchedEffect(layout.slots,ui.folder?.id) {
            ui.folder?.let { active -> ui.folder=layout[layout.find(active.id)]?.takeIf(Tile::folder) }
        }
        PagerEvents(ui,pages,prevPages,fromHome)
        val expanded=overlayDepth(ui)
        val preview=customizationDepth(ui)
        val status = rememberDeviceStatus(
            observeWifi = requested.showStatus || ui.panel == Panel.Settings,
            observePower = requested.showStatus || requested.chargeAnimation || ui.panel == Panel.Settings
        )
        // Library and retained search may have hundreds of hidden miniatures.
        // Keep them on the committed theme through a Home-only preview.
        val saved=rememberSettledTheme(layout.look,wall,size)
        val print=printFor(look.wall)
        val palette=Preset.forWall(look.wall)
        val glassOpacity=look.opacity/100f
        val wallState=rememberUpdatedState(wall)
        val paletteState=rememberUpdatedState(palette)
        val glassOpacityState=rememberUpdatedState(glassOpacity)
        val reducedGlassState=rememberUpdatedState(look.reduced)
        val plateState=rememberUpdatedState(look.plate)
        val printState=rememberUpdatedState(print)

        CompositionLocalProvider(LocalOverscrollFactory provides null,
            LocalSession provides ui, LocalWall provides wall, LocalWallState provides wallState,
            LocalStatus provides status,
            LocalPrint provides print, LocalPrintState provides printState,
            LocalPlate provides look.plate, LocalPlateState provides plateState,
            LocalPalette provides palette, LocalPaletteState provides paletteState,
            LocalIconFinish provides rememberIconFinish(look),
            LocalControls provides Controls(look.large, requested.showStatus, requested.chargeAnimation, requested.hideBeforeTyping),
            LocalReducedGlass provides look.reduced, LocalReducedGlassState provides reducedGlassState,
            LocalApps provides model.apps, LocalInventory provides inventory, LocalViewport provides size,
            LocalGlassOpacity provides glassOpacity, LocalGlassOpacityState provides glassOpacityState) {
            fun libraryOffset()=(pager.currentPage+pager.currentPageOffsetFraction-pages+1).coerceIn(0f,1f)
            fun dimAlpha()=max(max(expanded.value,ui.progress),libraryOffset()).coerceIn(0f,1f)
            Backdrop(wall,guard,requested.protectPhotos,::dimAlpha)
            wall?.let { prepared -> Image(prepared.dimBitmap,null,Modifier.fillMaxSize().drawWithContent {
                if(dimAlpha()>.001f) drawContent()
            }.graphicsLayer {
                val a=dimAlpha()
                compositingStrategy=if(a>=.999f) CompositingStrategy.Auto else CompositingStrategy.ModulateAlpha
                alpha=a
            },contentScale=ContentScale.FillBounds) }
            Box(Modifier.fillMaxSize().homeGestures(ui).windowInsetsPadding(insets)) {
                val top=insets.getTop(density)
                val left=insets.getLeft(density,LocalLayoutDirection.current)
                val inset=Offset(left.toFloat(),top.toFloat())
                // Keep the neighbor ready before touch. Defer its first composition
                // until Home has drawn, and bound backing layers on big displays.
                val cachePages=size.width.toLong()*size.height<=3_000_000L &&
                    !remember { activity.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice }
                var foreground by remember { mutableStateOf(true) }
                var neighbors by remember { mutableIntStateOf(0) }
                LifecycleEventEffect(Lifecycle.Event.ON_START) { foreground=true }
                LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
                    foreground=false
                    neighbors=0
                }
                val window=LocalWindowInfo.current
                val goal=if(wall!=null && cachePages && normalPages>1) 1 else 0
                if(neighbors<goal) {
                    LaunchedEffect(goal,window) {
                        while(neighbors<goal) {
                            // Do not start a large neighbor composition under the
                            // first long press, a swipe or a foreground app.
                            delay(350)
                            snapshotFlow {
                                window.isWindowFocused && !pager.isScrollInProgress &&
                                    ui.panel==Panel.None && !ui.editing && ui.folder==null &&
                                    !ui.pulling && ui.drag==null && ui.pressed==null && ui.pressHint==null
                            }.first { it }
                            neighbors++
                        }
                    }
                }
                val gridHeight=height-tray-64.dp
                val gap=if(compact) 0.dp else 12.dp
                val step=((gridHeight-gap)/rows).coerceIn(68.dp,112.dp)
                // Once the sheet covers the lower display, skip those hidden display
                // lists until Preview or dismissal using the animated sheet top edge.
                val screen=with(density) { IntSize(usableWidth.roundToPx(),height.roundToPx()) }
                val bufferPx=with(density) { 48.dp.toPx() }
                val minHeightPx=with(density) { 400.dp.toPx() }
                val coveredFrom=remember(screen,preview,bufferPx,minHeightPx) { derivedStateOf(structuralEqualityPolicy()) {
                    val p=preview.value
                    if(ui.panel==Panel.Customize && !ui.themePreview && p>.35f &&
                        screen.height>=minHeightPx) {
                        val sheet=ui.sheetSize
                        if(sheet.width>=screen.width*.85f && sheet.height>0) {
                            val topEdge=screen.height-sheet.height*p+bufferPx
                            topEdge/(1f-.16f*p)
                        } else Float.POSITIVE_INFINITY
                    } else Float.POSITIVE_INFINITY
                } }
                val pullDistance=with(density){ 135.dp.toPx() }
                val dragState=rememberDraggableState { delta ->
                    ui.beginPull()
                    ui.pull=(ui.pull+delta/pullDistance).coerceIn(0f,1f)
                }
                // The Search sheet covers and consumes pointer input while visible.
                // Keep the pager and drag detectors intact across keyboard transitions.
                val blocked by remember { derivedStateOf {
                    ui.folder!=null || ui.folderClosing || ui.retainedPanel!=null || (ui.panel!=Panel.None && ui.panel!=Panel.Search)
                } }
                val covered by remember { derivedStateOf {
                    ui.folder!=null || ui.folderClosing || ui.retainedPanel!=null || ui.panel!=Panel.None || ui.pulling || ui.progress>0f
                } }
                Box(Modifier.fillMaxSize().semantics {
                    if(covered) hideFromAccessibility()
                }.focusProperties {
                    onEnter={ if(covered) cancelFocusChange() }
                }.focusGroup().graphicsLayer {
                    val depth=max(expanded.value,ui.progress)
                    // Home cells occupy separate slots. Avoid allocating a full
                    // display-sized alpha buffer when fading the grid and dock.
                    compositingStrategy=CompositingStrategy.ModulateAlpha
                    scaleX=1f-.055f*depth-.16f*preview.value
                    scaleY=scaleX
                    translationY=-size.height*.08f*preview.value
                    // Complete the grid fade before the fully opaque results cover it.
                    alpha=(1f-max(expanded.value,ui.progress*1.22f)).coerceIn(0f,1f)
                }) {
                    HorizontalPager(pager,Modifier.fillMaxSize(),flingBehavior=PagerDefaults.flingBehavior(pager,snapAnimationSpec=Design.page),
                        userScrollEnabled=!blocked && !dragging && !ui.libraryQuery && ui.category==null,
                        beyondViewportPageCount=if(cachePages && normalPages>1) minOf(neighbors,1) else 0) { page ->
                        val plane=remember(inset) { GlassPlane(inset) }
                        LaunchedEffect(plane,page) {
                            snapshotFlow { ui.cuePage==page }.collect { plane.frozen=it }
                        }
                        CompositionLocalProvider(LocalPlane provides plane) {
                            Box(Modifier.fillMaxSize().onPlaced {
                                plane.frozen=ui.cuePage==page
                                plane.root=it
                            }) {
                                if(page==pages) Box(Modifier.fillMaxSize()) {
                                    val previewLibrary by remember(pages) { derivedStateOf {
                                        ui.draft!=null && ui.pager.currentPage==pages
                                    } }
                                    val appearance=if(previewLibrary) SettledAppearance(look,wall) else saved
                                    SettledTheme(appearance) { Library() }
                                }
                                else Column(Modifier.fillMaxSize().padding(bottom=tray+62.dp).draggable(dragState,Orientation.Vertical,
                                    enabled=!ui.editing && !blocked,
                                    onDragStopped={ velocity ->
                                        if (ui.pulling) ui.search(velocity>600f || (velocity> -600f && ui.progress>.42f),velocity/pullDistance)
                                    })) {
                                    // A row keeps one display texture when it moves, even
                                    // with nine miniatures per folder. No new layer on hold.
                                    Column(Modifier.fillMaxWidth()) {
                                        Spacer(Modifier.height(gap))
                                        repeat(rows) { row ->
                                            val y=with(density){ (gap+step*row).toPx() }
                                            val rowStart=DOCK+page*capacity+row*columns
                                            val cacheRow=cachePages && layout.rowOccupied(rowStart,columns)
                                            Row(Modifier.fillMaxWidth().height(step).drawWithContent {
                                                if(y<coveredFrom.value) drawContent()
                                            }.graphicsLayer {
                                                val keepLayer=foreground && cacheRow &&
                                                    (pager.currentPage==page || pager.isScrollInProgress || ui.cuePage==page)
                                                compositingStrategy=if(keepLayer)
                                                    CompositingStrategy.Offscreen else CompositingStrategy.Auto
                                                if(ui.cuePage==page) {
                                                    val tilt=editRotation(row,ui.cuePhase)
                                                    rotationZ=tilt*.26f
                                                    translationX=tilt*1.2.dp.toPx()
                                                }
                                            }.padding(horizontal=Design.gutter)) {
                                                repeat(columns) { col ->
                                                    val address=rowStart+col
                                                    Cell(address,layout[address],Modifier.weight(1f).fillMaxHeight())
                                                }
                                            }
                                        }
                                    }
                                    EmptySpace(page,Modifier.fillMaxWidth().weight(1f).padding(horizontal=Design.gutter))
                                }
                            }
                        }
                    }
                    // Retain the dock at the library edge. Translating a layer keeps
                    // composition, measurements and artwork out of the return swipe.
                    val dockPlane=remember(inset,size,height,tray) {
                        GlassPlane(inset+Offset(0f,with(density){ (height-tray-62.dp).toPx() }))
                    }
                    CompositionLocalProvider(LocalPlane provides dockPlane) {
                        val dockY=with(density){ (height-tray-62.dp).toPx() }
                        val dockHidden by remember(pager,ui) { derivedStateOf { pager.currentPage>=ui.pages } }
                        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .then(if(dockHidden) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier)
                            .focusProperties {
                                onEnter={ if(dockHidden) cancelFocusChange() }
                            }.focusGroup()
                            .drawWithContent {
                                if(dockY<coveredFrom.value) drawContent()
                            }.graphicsLayer {
                                translationX=size.width*libraryOffset()*(if(ui.rtl) 1f else -1f)
                            }.onPlaced { dockPlane.root=it },horizontalAlignment=Alignment.CenterHorizontally) {
                            Toolbar(ui,pager,pages)
                            Box(Modifier.graphicsLayer {
                                compositingStrategy=if(foreground && cachePages && !dockHidden) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                            }.padding(top=6.dp,bottom=8.dp)) {
                                Glass(Modifier.widthIn(max=510.dp).fillMaxWidth().padding(horizontal=14.dp).height(tray),tray*.45f) {
                                    Row(Modifier.fillMaxSize().padding(horizontal=2.dp)) {
                                        repeat(DOCK) { i -> Cell(i,layout[i],Modifier.weight(1f).fillMaxHeight(),dock=true) }
                                    }
                                }
                            }
                        }
                    }
                }
                ChargingNotice(ui, tray, usableWidth) {
                    // Only examine placements at the start of a charging event.
                    val first=DOCK+pager.currentPage*capacity
                    val last=(capacity-1 downTo 0).firstOrNull { layout[first+it]!=null }
                    val used=if(last==null) 0 else 1+last/columns
                    gridHeight-gap-step*used
                }
                FolderLayer()
                DragLayer()
                SettledTheme(saved) { SearchHost(ui,inset,cachePages) }
                Panels()
            }
            PressHint(ui)
        }
    }
}

private data class SettledAppearance(val look:Look,val wall:Wallpaper?)

@Composable
private fun rememberSettledTheme(look:Look,wall:Wallpaper?,size:IntSize):SettledAppearance {
    // This holds only the committed bitmap for the current viewport. Drop
    // obsolete copies on commit, replacement or a photo deletion.
    var last by remember(look.wall,size) { mutableStateOf<Wallpaper?>(null) }
    val match=wall?.key==look.wall
    if(match) SideEffect { last=wall }
    return SettledAppearance(look,if(match) wall else last)
}

@Composable
private fun SettledTheme(saved:SettledAppearance,content:@Composable ()->Unit) {
    val look=saved.look
    val print=printFor(look.wall)
    val palette=Preset.forWall(look.wall)
    val glassOpacity=look.opacity/100f
    val wallState=rememberUpdatedState(saved.wall)
    val paletteState=rememberUpdatedState(palette)
    val glassOpacityState=rememberUpdatedState(glassOpacity)
    val reducedGlassState=rememberUpdatedState(look.reduced)
    val plateState=rememberUpdatedState(look.plate)
    val printState=rememberUpdatedState(print)
    CompositionLocalProvider(LocalWall provides saved.wall, LocalWallState provides wallState,
        LocalPrint provides print, LocalPrintState provides printState,
        LocalPlate provides look.plate, LocalPlateState provides plateState,
        LocalIconFinish provides rememberIconFinish(look),
        LocalReducedGlass provides look.reduced, LocalReducedGlassState provides reducedGlassState,
        LocalGlassOpacity provides glassOpacity, LocalGlassOpacityState provides glassOpacityState,
        LocalPalette provides palette, LocalPaletteState provides paletteState, content=content)
}

// A single gesture cue, then leave the GPU idle. The stagger is calculated
// by each row's layer. Paging, lifting an app or opening a sheet takes priority.
@Composable
private fun EditCue(ui:Session) {
    LaunchedEffect(ui.editing) {
        if(!ui.editing || !android.animation.ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        val page=ui.pager.currentPage
        if(page>=ui.pages || ui.drag!=null) return@LaunchedEffect
        ui.cuePhase=0f
        ui.cuePage=page
        try {
            AnimationState(0f).animateTo(1f,tween(560,easing=LinearEasing)) {
                if(ui.pager.isScrollInProgress || ui.drag!=null || ui.panel!=Panel.None || ui.folder!=null)
                    cancelAnimation()
                else ui.cuePhase=value
            }
        } finally { ui.cuePage=-1 }
    }
}

// Both sources are opaque. Keep the lower image solid and blend only the
// incoming image, avoiding full-window alpha layers and a dip to black.
// At most two wallpapers are on screen even when a fade is interrupted.
@Composable
private fun Backdrop(wall:Wallpaper?,guard:ScreenGuard,protect:Boolean,dimAlpha:()->Float) {
    var under by remember { mutableStateOf<Wallpaper?>(null) }
    var over by remember { mutableStateOf<Wallpaper?>(null) }
    val mix=remember { Animatable(1f) }
    LaunchedEffect(wall) {
        if(wall==null) return@LaunchedEffect
        if(wall===over) {
            if(under!=null) {
                mix.animateTo(1f,tween(Design.fade))
                under=null
            }
            return@LaunchedEffect
        }
        if(wall===under) {
            // A quick Cancel can reuse the original bitmap. Reverse from the
            // current blend instead of jumping to either fully opaque image.
            mix.animateTo(0f,tween(Design.fade))
            over=wall
            under=null
            mix.snapTo(1f)
            return@LaunchedEffect
        }
        val current=if(mix.value<.5f) under else over
        if(current===wall || current==null) {
            over=wall
            under=null
            mix.snapTo(1f)
        } else {
            mix.snapTo(0f)
            under=current
            over=wall
            mix.animateTo(1f,tween(Design.fade))
            under=null
        }
    }
    ProtectWindow(guard,protect && (wall?.isPhoto==true || over?.isPhoto==true || under?.isPhoto==true))
    // Keep Android's icons readable during rapid reversals. Changing bar
    // appearance now follows the visible print, off the first upload frame.
    val paper by remember { derivedStateOf(structuralEqualityPolicy()) {
        paperBars(under?.key,over?.key,mix.value)
    } }
    if(paper) {
        val ui=LocalSession.current
        PaperSystemBars(ui.activity,ui)
    }
    // Each layer contains exactly one opaque image. Animate the incoming
    // layer's alpha without recording two full-screen draws every frame or
    // allocating an intermediate texture. Keep the same layer at rest.
    val first=under
    val second=over
    if(second==null) {
        Spacer(Modifier.fillMaxSize().background(Color(0xff15224e)))
    } else {
        if(first!=null) WallpaperLayer(first,null,dimAlpha)
        WallpaperLayer(second,if(first!=null) mix else null,dimAlpha)
    }
}

@Composable
private fun WallpaperLayer(wall:Wallpaper,opacity:Animatable<Float,AnimationVector1D>?,dimAlpha:()->Float) {
    Canvas(Modifier.fillMaxSize().drawWithContent {
        if(dimAlpha()<.999f) drawContent()
    }.graphicsLayer {
        compositingStrategy=CompositingStrategy.ModulateAlpha
        alpha=opacity?.value ?: 1f
    }) {
        drawImage(wall.imageBitmap,dstSize=IntSize(size.width.roundToInt(),size.height.roundToInt()))
    }
}

// Let Android draw its own indicators with dark ink on the light print.
@Composable
private fun PaperSystemBars(activity:android.app.Activity, ui:Session) {
    val bars=remember(activity) { androidx.core.view.WindowCompat.getInsetsController(activity.window,activity.window.decorView) }
    val home by remember(ui) { derivedStateOf {
        ui.folder==null && ui.pager.currentPage<ui.pages && ui.progress<.5f &&
            (ui.panel==Panel.None || ui.panel==Panel.Customize || ui.panel==Panel.Search)
    } }
    val lightNav by remember(ui) { derivedStateOf {
        home && (ui.panel!=Panel.Customize || ui.themePreview)
    } }
    DisposableEffect(bars,home,lightNav) {
        bars.isAppearanceLightStatusBars=home
        bars.isAppearanceLightNavigationBars=lightNav
        onDispose {
            bars.isAppearanceLightStatusBars=false
            bars.isAppearanceLightNavigationBars=false
        }
    }
}

// Keep page changes, modal state and Search out of Home's layout scope.
@Composable
private fun PagerEvents(ui:Session,pages:Int,prevPages:Int,fromHome:Boolean) {
    val pager=ui.pager
    LaunchedEffect(pager.settledPage,pages,prevPages) {
        if(pages==prevPages && pager.settledPage<pages) {
            ui.libraryQuery=false
            ui.category=null
            if(ui.panel!=Panel.Search) ui.query=""
        }
    }
    BackHandler(fromHome || ui.panel!=Panel.None || ui.retainedPanel!=null || ui.editing ||
        ui.folder!=null || ui.folderClosing || ui.pulling || ui.progress>0f || pager.currentPage>0) { ui.back() }
}

@Composable
private fun overlayDepth(ui:Session):State<Float> {
    val open by remember { derivedStateOf {
        ui.folder!=null || ui.panel==Panel.Menu || ui.panel==Panel.Settings || ui.panel==Panel.Organize || ui.panel==Panel.Move
    } }
    return animateFloatAsState(if(open)1f else 0f,if(ui.folder==null) Design.settle else Design.expand,label="depth")
}

@Composable
private fun customizationDepth(ui:Session):State<Float> {
    val active by remember { derivedStateOf { ui.panel==Panel.Customize && !ui.themePreview } }
    return animateFloatAsState(if(active)1f else 0f,Design.panel,label="preview")
}

@Composable
private fun SearchHost(ui:Session,inset:Offset,cachePages:Boolean) {
    val visible by remember { derivedStateOf { ui.progress>0f || ui.panel==Panel.Search } }
    // Library owns the only field while its search is open. Dropping the
    // retention marker also avoids rebuilding Home Search during Library exit.
    var retained by remember(cachePages,ui.libraryQuery) { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { retained=false }
    if(cachePages && !retained && !visible && !ui.libraryQuery && LocalWallState.current.value!=null) {
        // Pay the one-time text field setup cost on a quiet Home screen.
        // SearchLayer keeps this bar disabled, off-screen and without results.
        // Opening by tap or pull always bypasses the idle wait.
        val window=LocalWindowInfo.current
        var resumed by remember { mutableStateOf(false) }
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
            resumed=true
            onPauseOrDispose { resumed=false }
        }
        LaunchedEffect(ui,window) {
            snapshotFlow {
                resumed && window.isWindowFocused && ui.panel==Panel.None && !ui.editing &&
                    !ui.pulling && ui.folder==null && ui.drag==null && ui.pressed==null &&
                    ui.pressHint==null && !ui.pager.isScrollInProgress &&
                    ui.pager.currentPage<ui.pager.pageCount-1
            }.collectLatest { idle ->
                if(idle) {
                    delay(1500)
                    retained=true
                }
            }
        }
    }
    if(visible && cachePages && !retained) SideEffect { retained=true }
    if(visible || (retained && cachePages && !ui.libraryQuery)) {
        // The field translates upward by 78 dp as Search closes. Clip the
        // retained sheet and move it beyond both the lift and touch slop.
        Box(Modifier.fillMaxSize().graphicsLayer {
            clip=!visible
            translationY=if(visible) 0f else size.height+112.dp.toPx()
            alpha=if(visible) 1f else 0f
            compositingStrategy=CompositingStrategy.ModulateAlpha
        }) { SearchLayer(inset) }
    }
}

@Composable
private fun EmptySpace(page:Int,modifier:Modifier) {
    val ui=LocalSession.current
    DisposableEffect(page) { onDispose { ui.hits.remove("free$page") } }
    Box(modifier.onPlaced { ui.hits["free$page"]=Hit(null,it,-1) })
}

// The window moves through logical pages. Its visible dot centers stay in
// the capsule even when the number of Home pages exceeds the display cap.
internal fun activeDot(position:Float,total:Int,count:Int):Float {
    val page=position.coerceIn(0f,(total-1).toFloat())
    val start=(page-(count-1)*.5f).coerceIn(0f,(total-count).toFloat())
    return page-start
}

@Composable
private fun Toolbar(ui:Session,pager:PagerState,pages:Int) {
    // The full-screen cover in Panels handles taps and accessibility. Use
    // the Search slot for a hint so no icon or dock artwork is obscured.
    if (ui.themePreview) {
        Pill(R.string.back_to_themes) { ui.back() }
    } else if (ui.editing) {
        Row(Modifier.heightIn(min=48.dp).fillMaxWidth().padding(horizontal=10.dp),
            horizontalArrangement=Arrangement.spacedBy(5.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically) {
            val hint by remember(ui) { derivedStateOf {
                ui.drag?.let { drag ->
                    when {
                        drag.over<0 -> R.string.cancel_drag
                        drag.grouping -> R.string.group_hint
                        else -> R.string.drag_hint
                    }
                } ?: 0
            } }
            if(hint==0) {
                val customizeLabel=stringResource(R.string.customize)
                val organizeLabel=if(!ui.model.recovering) stringResource(R.string.organize) else null
                val undoLabel=if(ui.model.canUndo) stringResource(R.string.undo) else null
                val doneLabel=stringResource(R.string.done)
                Pill(R.string.customize,Modifier.weight((customizeLabel.length+3).toFloat(),fill=false)) {
                    ui.draft=ui.home.look; ui.panel=Panel.Customize
                }
                if(organizeLabel!=null) Pill(R.string.organize,Modifier.weight((organizeLabel.length+3).toFloat(),fill=false)) {
                    ui.panel=Panel.Organize
                }
                if(undoLabel!=null) Pill(R.string.undo,Modifier.weight((undoLabel.length+3).toFloat(),fill=false)) {
                    ui.undo()
                }
                Pill(R.string.done,Modifier.weight((doneLabel.length+3).toFloat(),fill=false)) {
                    ui.editing=false
                }
            } else Text(stringResource(hint),maxLines=1,overflow=TextOverflow.Ellipsis,
                fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold,
                style=androidx.compose.material3.LocalTextStyle.current.copy(shadow=Shadow(Color.Black,Offset.Zero,9f)))
        }
    } else if (ui.undoVisible && ui.model.canUndo) Pill(R.string.undo) { ui.undo() }
    else {
        val dots=remember { Animatable(0f) }
        LaunchedEffect(pager) {
            snapshotFlow { pager.isScrollInProgress }.collectLatest { paging ->
                val target=if(paging) 1f else 0f
                if(dots.value!=target) {
                    if(!paging) delay(650)
                    dots.animateTo(target,tween(140))
                }
            }
        }
        val library=stringResource(R.string.library)
        val edit=stringResource(R.string.edit)
        val next=stringResource(R.string.next)
        val previous=stringResource(R.string.previous)
        val action=stringResource(R.string.search)
        // A single lens and two separate 48 dp hit targets. Keep Search at the
        // center tap point even while paging or wearing a three-digit percentage.
        val status=LocalControls.current.showStatus
        val density=LocalDensity.current
        val paletteState=LocalPaletteState.current
        val wallState=LocalWallState.current
        val dense by remember { derivedStateOf { wallState.value?.needsContrast()==true } }
        Box(contentAlignment=Alignment.Center) {
            val count=min(9,pages+1)
            val fontScale=density.fontScale
            val extraWidth=if(fontScale>1.25f) ((fontScale-1.25f)*32f).dp.coerceAtMost(32.dp) else 0.dp
            val searchWidth=max(102,11*count+18).dp+extraWidth
            val statusWidth=if(status) 80.dp else 0.dp
            val pillHeight=with(density) { 34.dp.coerceAtLeast(13.sp.toDp()+18.dp) }
            Glass(Modifier.width(searchWidth+statusWidth).height(pillHeight),pillHeight/2,dense=dense) {}
            Row(verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.width(searchWidth).heightIn(min=48.dp).semantics {
                    text=androidx.compose.ui.text.AnnotatedString(action)
                    customActions=buildList {
                        add(CustomAccessibilityAction(library) { ui.go(pages); true })
                        add(CustomAccessibilityAction(edit) { ui.editing=true; true })
                        add(CustomAccessibilityAction(next) { ui.go(pager.currentPage+1); true })
                        if(pager.currentPage>0) add(CustomAccessibilityAction(previous) { ui.go(pager.currentPage-1); true })
                    }
                }.clickable(interactionSource=null,indication=null) { ui.search(true) },contentAlignment=Alignment.Center) {
                    Row(Modifier.padding(horizontal=5.dp).graphicsLayer { alpha=1f-dots.value }.clearAndSetSemantics {},
                        horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically) {
                        Magnifier(13.dp)
                        Text(action,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    Canvas(Modifier.matchParentSize().graphicsLayer {}) {
                        val opacity=dots.value
                        if(opacity<=0f) return@Canvas
                        val accent=paletteState.value.accent
                        val position=pager.currentPage+pager.currentPageOffsetFraction
                        val active=activeDot(position,pages+1,count)
                        val step=11.dp.toPx()*(if(layoutDirection==LayoutDirection.Rtl) -1f else 1f)
                        repeat(count) { i ->
                            val weight=(1f-abs(i-active)).coerceIn(0f,1f)
                            drawCircle(lerp(Color.White,accent,weight),3.dp.toPx()*(.87f+.2f*weight),
                                center+Offset((i-(count-1)*.5f)*step,0f),opacity*(.4f+.6f*weight))
                        }
                    }
                }
                if(status) HomeStatus(Modifier.width(statusWidth).height(48.dp))
            }
        }
    }
}

@Composable
private fun DragLayer() {
    val ui=LocalSession.current
    // Only placement follows each pointer sample. Hover, page turning
    // and the icon itself depend on discrete target changes.
    val lifted by remember(ui) { derivedStateOf { ui.drag?.id } }
    val id=lifted ?: return
    val over=remember(ui) { derivedStateOf { ui.drag?.over ?: -1 } }.value
    val size=76.dp
    val density=LocalDensity.current
    val edge=with(density){ 28.dp.toPx() }
    val origin=remember { mutableStateOf(Offset.Zero) }
    val layerWidth=remember { mutableIntStateOf(0) }
    val direction by remember(ui,edge) { derivedStateOf {
        val width=layerWidth.intValue
        if(width<=0) return@derivedStateOf 0
        val x=(ui.drag?.point?.x ?: return@derivedStateOf 0)-origin.value.x
        when {
            x<edge -> -1
            x>width-edge -> 1
            else -> 0
        }*(if(ui.rtl)-1 else 1)
    } }
    val edgeDirection=direction
    LaunchedEffect(id,edgeDirection,ui.pager.settledPage,ui.pages) {
        if(edgeDirection!=0) {
            delay(460)
            if(ui.drag?.id!=id || direction!=edgeDirection) return@LaunchedEffect
            val page=ui.pager.currentPage+edgeDirection
            if(page in 0 until ui.pages) {
                ui.pager.animateScrollToPage(page)
                ui.drag?.takeIf { it.id==id }?.let { ui.drag=it.copy(over=ui.target(it.point),grouping=false) }
            }
        }
    }
    val layout=ui.home
    val tile=remember(layout,id) { layout[layout.find(id)]?.takeIf { it.id==id } ?: Tile(id) }
    val target=layout[over]
    LaunchedEffect(id,over,target,tile.folder) {
        if(target!=null && !target.contains(id) && !tile.folder && tile.id!=CLOCK && target.id!=CLOCK) {
            delay(Design.hover)
            val drag=ui.drag
            if(drag?.id==id && drag.over==over && ui.home[over]==target) ui.drag=drag.copy(grouping=true)
        }
    }
    val lift=remember { Animatable(.8f) }
    LaunchedEffect(Unit) { lift.animateTo(1f,Design.release) }
    Box(Modifier.fillMaxSize().onGloballyPositioned {
        origin.value=it.positionInRoot()
        layerWidth.intValue=it.size.width
    }) {
        Box(Modifier.offset {
            val h=size.toPx()/2
            val point=ui.drag?.point ?: return@offset IntOffset.Zero
            (point-origin.value-Offset(h,h)).round()
        }.size(size).graphicsLayer { scaleX=lift.value; scaleY=scaleX }) { Face(tile,size) }
    }
}

// The orange bend in Apex crosses Search even though most of the print is dark.
private fun Wallpaper.needsContrast() = bright || isPhoto || key==Preset.Apex.wall
