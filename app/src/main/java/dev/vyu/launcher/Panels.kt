package dev.vyu.launcher

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.SubcomposeLayoutState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

// Probe the exact top step-grid candidate first so fitting labels measure in
// one pass instead of binary-searching from the midpoint. Fall back to the
// exact StepBased search whenever that top size overflows.
internal inline fun resolveFastStepPx(
    minPx: Float,
    maxPx: Float,
    stepPx: Float,
    overflows: (Float) -> Boolean
): Float {
    if (stepPx <= 0f || maxPx <= minPx) return minPx
    var simLo = minPx
    while (maxPx - simLo >= stepPx) {
        val mid = (simLo + maxPx) / 2f
        if (mid <= simLo) break
        simLo = mid
    }
    var topPx = kotlin.math.floor(((simLo - minPx) / stepPx).toDouble()).toFloat() * stepPx + minPx
    if (topPx + stepPx <= maxPx) topPx += stepPx
    if (!overflows(topPx)) return topPx

    var min = minPx
    var max = maxPx
    var current = (min + max) / 2f
    while (max - min >= stepPx) {
        if (current <= min || current >= max) break
        if (overflows(current)) max = current else min = current
        current = (min + max) / 2f
    }
    current = kotlin.math.floor(((min - minPx) / stepPx).toDouble()).toFloat() * stepPx + minPx
    if (current + stepPx <= maxPx && current + stepPx < topPx && !overflows(current + stepPx)) {
        current += stepPx
    }
    return current
}

internal class FastStepAutoSize(
    private val minFontSize: TextUnit,
    private val maxFontSize: TextUnit,
    private val stepSize: TextUnit = 0.25.sp
) : TextAutoSize {
    init {
        require(minFontSize != TextUnit.Unspecified && maxFontSize != TextUnit.Unspecified && stepSize != TextUnit.Unspecified)
        require(minFontSize.value >= 0f && maxFontSize.value >= 0f && stepSize.value > 0f)
    }

    override fun TextAutoSizeLayoutScope.getFontSize(
        constraints: Constraints,
        text: AnnotatedString
    ): TextUnit {
        val px = resolveFastStepPx(minFontSize.toPx(), maxFontSize.toPx(), stepSize.toPx()) { candidate ->
            performLayout(constraints, text, candidate.toSp()).didOverflow()
        }
        return px.toSp()
    }

    private fun TextLayoutResult.didOverflow(): Boolean = when (layoutInput.overflow) {
        TextOverflow.Clip, TextOverflow.Visible -> didOverflowWidth || didOverflowHeight
        TextOverflow.StartEllipsis, TextOverflow.MiddleEllipsis, TextOverflow.Ellipsis -> when (lineCount) {
            0 -> false
            1 -> isLineEllipsized(0)
            else -> if (layoutInput.overflow == TextOverflow.Ellipsis) isLineEllipsized(lineCount - 1)
                else didOverflowWidth || didOverflowHeight
        }
        else -> didOverflowWidth || didOverflowHeight
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is FastStepAutoSize &&
            minFontSize == other.minFontSize &&
            maxFontSize == other.maxFontSize &&
            stepSize == other.stepSize)

    override fun hashCode(): Int {
        var result = minFontSize.hashCode()
        result = 31 * result + maxFontSize.hashCode()
        result = 31 * result + stepSize.hashCode()
        return result
    }
}

private val TabAutoSize = FastStepAutoSize(8.sp, 14.sp)
private val CardAutoSize = FastStepAutoSize(9.sp, 13.sp)
private val ActionAutoSize = FastStepAutoSize(9.sp, 14.sp)
private val PillAutoSize = FastStepAutoSize(10.sp, 14.sp, 0.5.sp)
private val StyleAutoSize = FastStepAutoSize(9.sp, 12.sp)
private val IconStyleLabels = listOf(R.string.default_style, R.string.dark, R.string.clear, R.string.tinted)
private val CardShape = RoundedCornerShape(17.dp)
private val RainbowTones = List(7) { Color.hsv(it * 60f, .78f, 1f) }
private val RainbowTonesRtl = RainbowTones.asReversed()

@Composable
fun Pill(id:Int,modifier:Modifier=Modifier,act:()->Unit) {
    Box(modifier.heightIn(min=48.dp).clickable { act() },contentAlignment=Alignment.Center) {
        Glass(radius=24.dp,dense=true) {
            Text(stringResource(id),Modifier.padding(horizontal=11.dp,vertical=9.dp),fontWeight=FontWeight.Medium,
                autoSize=PillAutoSize,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun Panels() {
    val ui=LocalSession.current
    val active=ui.panel.takeUnless { it==Panel.None || it==Panel.Search }
    val entry=remember { Animatable(0f) }
    LaunchedEffect(active) {
        if(active!=null) {
            ui.retainedPanel=active
            entry.animateTo(1f,Design.panel)
        } else if(ui.retainedPanel!=null) {
            entry.animateTo(0f,tween(150,easing=FastOutLinearInEasing))
            ui.retainedPanel=null
        }
    }
    val panel=active ?: ui.retainedPanel
    if(panel!=null && panel!=Panel.Customize) {
        BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
            PanelContent(ui,panel,entry,maxHeight)
        }
    } else if(ui.editing || panel==Panel.Customize) {
        CustomizeHost(ui,entry)
    }
}

// Opening the sheet should only require a placement pass. Keep the slot
// content and measure policy stable when the toolbar button is tapped, and
// retain the placed sheet off-screen across Cancel while staying in Edit mode.
@Composable
private fun CustomizeHost(ui:Session,entry:Animatable<Float,AnimationVector1D>) {
    val slots=remember { SubcomposeLayoutState() }
    val visible=remember(ui) { derivedStateOf {
        ui.panel==Panel.Customize || ui.retainedPanel==Panel.Customize
    } }
    val retained=remember { mutableStateOf(false) }
    val editSession=remember { mutableIntStateOf(0) }
    val hidden=remember(ui) { derivedStateOf { retained.value && !visible.value } }
    LaunchedEffect(ui) {
        snapshotFlow { Triple(ui.editing, visible.value, retained.value) }.collect { (editing, vis, ret) ->
            if(vis && !ret) retained.value=true
            else if(!editing && !vis && ret) {
                retained.value=false
                editSession.intValue++
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val maxH=remember { mutableStateOf(maxHeight) }.apply { value=maxHeight }
        val content:@Composable ()->Unit=remember(ui,entry,hidden) {
            { PanelContent(ui,Panel.Customize,entry,maxH.value,hidden) }
        }
        WarmCustomize(ui,slots,visible,retained,editSession,constraints,content)
        SubcomposeLayout(slots,Modifier.fillMaxSize()) { limits ->
            val sheet=if(visible.value || retained.value) subcompose(Panel.Customize,content).single().measure(limits) else null
            layout(limits.maxWidth,limits.maxHeight) { sheet?.place(0,0) }
        }
    }
}

// apply() and premeasure() run on different frames. A swipe between them
// cancels the coroutine, but the layout still owns the unplaced slot.
// Retain its handle for the next idle frame, without composing it twice.
internal class CustomizeWarmup {
    var pending:SubcomposeLayoutState.PrecomposedSlotHandle?=null
    var finished=false
        private set

    fun finish() {
        pending=null
        finished=true
    }

    fun premeasureIfIdle(idle:Boolean,bounds:Constraints) {
        val slot=pending ?: return
        if(!idle || slot.placeablesCount==0) return
        slot.premeasure(0,bounds)
        finish()
    }
}

// The slot is never placed, focusable or accessible during preparation.
@Composable
private fun WarmCustomize(
    ui:Session, slots:SubcomposeLayoutState, visible:State<Boolean>,
    retained:State<Boolean>, editSession:State<Int>, bounds:Constraints, content:@Composable ()->Unit
) {
    val available by remember(ui) { derivedStateOf {
        !retained.value && ui.editing && ui.panel==Panel.None && ui.folder==null && ui.drag==null &&
            ui.pager.currentPage<ui.pages && !ui.pager.isScrollInProgress && ui.cuePage<0
    } }
    val session=editSession.value
    val warm=remember(slots,session) { CustomizeWarmup() }
    LaunchedEffect(available,bounds,warm) {
        if(visible.value || retained.value) warm.finish()
        if(!available || warm.finished) return@LaunchedEffect
        if(warm.pending==null) {
            // Defer precomposition until after the edit cue settles so slices
            // never contend with the wiggle animation.
            withFrameNanos { }
            if(visible.value || !available) return@LaunchedEffect
            val work=slots.createPausedPrecomposition(Panel.Customize,content)
            try {
                while(!work.isComplete) {
                    withFrameNanos { }
                    if(visible.value || !available) return@LaunchedEffect
                    if(work.isComplete) break
                    val start=System.nanoTime()
                    work.resume { System.nanoTime()-start>=2_000_000L }
                }
                warm.pending=work.apply()
            } finally {
                // A tap can arrive between slices. Let subcompose adopt that
                // partial slot instead of cancelling it just before measurement.
                if(warm.pending==null && !visible.value) work.cancel()
            }
            withFrameNanos { }
        }
        snapshotFlow { available && ui.cuePage<0 && !visible.value }.first { it }
        // Let the pager or edit cue present its final settling frame before measuring.
        withFrameNanos { }
        withFrameNanos { }
        warm.premeasureIfIdle(available && ui.cuePage<0 && !visible.value,bounds)
    }
}

@Composable
private fun PanelContent(
    ui:Session, panel:Panel, entry:Animatable<Float,AnimationVector1D>,
    height:Dp, hidden:State<Boolean>?=null
) {
    // An unplaced warm slot has no input or semantics. Build it with the
    // same modifiers as an open sheet, adding the shield only on exit.
    val closing by remember(ui,panel) { derivedStateOf {
        ui.retainedPanel==panel && (ui.panel==Panel.None || ui.panel==Panel.Search)
    } }
    val customize=panel==Panel.Customize
    val isHidden=customize && hidden?.value==true
    val menu=panel==Panel.Menu
    val preview=customize && ui.themePreview && !isHidden
    val systemBars=WindowInsets.systemBars.union(WindowInsets.displayCutout)
    // Keep the sheet mounted. This preserves its scroll position, selected
    // collection, checkbox and pending private photo throughout the preview.
    val tucked=remember { Animatable(0f) }
    LaunchedEffect(preview,isHidden) {
        if(isHidden) tucked.snapTo(0f)
        else {
            val target=if(preview) 1f else 0f
            if(tucked.targetValue!=target || tucked.value!=target) tucked.animateTo(target,Design.panel)
        }
    }
    val access=if(closing || isHidden) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier
    val focusGuard=if(closing || isHidden) Modifier.focusProperties {
        onEnter={ cancelFocusChange() }
    }.focusGroup() else Modifier
    val viewport=LocalViewport.current
    val density=LocalDensity.current
    val layoutDirection=LocalLayoutDirection.current
    val initialAnchor=if(viewport.width>0 && viewport.height>0) {
        val left=systemBars.getLeft(density,layoutDirection)
        val right=systemBars.getRight(density,layoutDirection)
        val bottom=systemBars.getBottom(density)
        Offset((viewport.width+left-right)/2f,(viewport.height-bottom).toFloat())
    } else Offset.Zero
    var anchor by remember(initialAnchor) { mutableStateOf(initialAnchor) }
    val placement=if(customize) Modifier.onGloballyPositioned {
        if(hidden?.value!=true) {
            val next=it.positionInRoot()+Offset(it.size.width/2f,it.size.height.toFloat())
            if((next-anchor).getDistanceSquared()>1f) anchor=next
        }
    } else Modifier
    val overlayGuard=if(isHidden) Modifier else Modifier.guardOverlay(panel to preview) {
        ui.panel==panel && ui.themePreview==preview
    }
    Box(Modifier.fillMaxSize().then(placement).then(access).then(focusGuard)
        .then(overlayGuard),contentAlignment=if(customize) Alignment.BottomCenter else Alignment.Center) {
        // Back can arrive between down and up, before the next composition.
        // The old target must not dismiss a newly exposed surface as well.
        if(!preview && !isHidden) Box(Modifier.matchParentSize().clickable(interactionSource=null,indication=null) {
            if(ui.panel==panel && !ui.themePreview) ui.back()
        })
        val sheetAccess=if(preview) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier
        Glass(sheetAccess.graphicsLayer {
            val p=entry.value
            val fold=tucked.value.coerceIn(0f,1f)
            if(customize) {
                val hide=hidden?.value==true
                // Slide the opaque sheet as a unit. Blending it through an
                // extra full-panel texture also repainted the rim each frame.
                // The sheet is laid out inside system bars. Move its top edge
                // and shadow past the navigation inset during full preview.
                val bottom=systemBars.getBottom(this)
                translationY=(if(hide) 1f else 1f-p+fold)*(size.height+bottom+Design.shadow.toPx())
                if(hide || fold>=1f || p<=0f) alpha=0f
            } else {
                compositingStrategy=CompositingStrategy.ModulateAlpha
                alpha=p.coerceIn(0f,1f)
                scaleX=1f-(1f-p)*.10f
                scaleY=scaleX
                translationY=(1f-p)*12.dp.toPx()
            }
        }.padding(horizontal=if(menu)32.dp else 14.dp,vertical=10.dp)
            .widthIn(max=if(menu)312.dp else 460.dp).fillMaxWidth()
            .heightIn(max=height*if(customize).65f else .94f)
            .then(if(customize) Modifier.onPlaced {
                if(hidden?.value!=true && ui.panel==Panel.Customize && ui.sheetSize!=it.size) ui.sheetSize=it.size
            } else Modifier).shieldTaps(),
            34.dp,true,
            interactive=false,
            sheetAnchor=if(customize) ({ anchor }) else null,
            shadow=customize,
            cacheBacking=true) {
            if (panel==Panel.Settings) SettingsPanel()
            else if (panel==Panel.Organize) OrganizePanel()
            else if (customize) Customize(hidden) else Column(
                Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement=Arrangement.spacedBy(5.dp)) {
                when(panel) {
                    Panel.Menu -> Menu()
                    Panel.Move -> MovePanel()
                    else -> Unit
                }
            }
        }
        if(preview) {
            val back=stringResource(R.string.back_to_themes)
            Box(Modifier.matchParentSize().semantics { contentDescription=back }
                .clickable(interactionSource=null,indication=null,role=Role.Button) {
                    if(ui.panel==panel && ui.themePreview) ui.back()
                })
        } else if(closing) Box(Modifier.matchParentSize().clickable(interactionSource=null,indication=null) { })
    }
}

@Composable
private fun Line(id:Int,selected:Boolean=false,danger:Boolean=false,onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(if(selected).24f else .065f))
        .clickable(onClick=onClick).heightIn(min=50.dp).padding(horizontal=14.dp,vertical=9.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text(stringResource(id),Modifier.weight(1f),color=if(danger)Color(0xffffb8b8) else Color.White,fontSize=15.sp)
        if(selected) Text("✓",fontWeight=FontWeight.SemiBold)
    }
}

@Composable
private fun Menu() {
    val ui=LocalSession.current
    val id=ui.menuId
    val tile=ui.home[ui.home.find(id)]
    val app=LocalInventory.current[id]
    val onHome=tile!=null
    val title=app?.label ?: tile?.title?.takeIf { it.isNotBlank() } ?:
        stringResource(if (id==CLOCK)R.string.time else R.string.unavailable)
    Row(Modifier.padding(bottom=10.dp,start=4.dp),verticalAlignment=Alignment.CenterVertically) {
        Face(if(tile?.id==id) tile else Tile(id),46.dp)
        Text(title,Modifier.padding(start=12.dp),fontWeight=FontWeight.SemiBold,fontSize=18.sp)
    }
    if(onHome) {
        Line(R.string.edit) {
            ui.leaveOverlays(); ui.editing=true
            ui.go(((ui.home.find(id)-DOCK)/ui.capacity).coerceAtLeast(0))
        }
        Line(R.string.move) { ui.panel=Panel.Move }
    } else if(app!=null) Line(R.string.add) {
        if (ui.panel!=Panel.Menu || ui.menuId!=id) return@Line
        ui.addShortcut(app)
        ui.back()
    }
    if(app!=null) Line(R.string.info) {
        ui.back()
        runCatching { ui.model.apps.launcher.startAppDetailsActivity(app.component,ui.model.apps.user,null,null) }
            .onFailure { ui.model.message(R.string.unavailable) }
    }
    Line(R.string.settings) { ui.leaveOverlays(); ui.panel=Panel.Settings }
    if(onHome) Line(R.string.remove,danger=true) {
        if (ui.panel!=Panel.Menu || ui.menuId!=id) return@Line
        ui.change(ui.home.remove(id))
        ui.back()
    }
}

@Composable
private fun MovePanel() {
    val ui=LocalSession.current
    var page by remember { mutableIntStateOf(ui.pager.currentPage.coerceAtMost(ui.pages-1)) }
    var group by remember { mutableStateOf(false) }
    Text(stringResource(R.string.move_to),fontSize=24.sp,fontWeight=FontWeight.SemiBold)
    if(ui.menuId!=CLOCK && ui.home[ui.home.find(ui.menuId)]?.let { it.id!=ui.menuId || !it.folder }==true)
        Line(R.string.group,group) { group=!group }
    val prevLabel=stringResource(R.string.previous)
    val nextLabel=stringResource(R.string.next)
    val rtl=LocalLayoutDirection.current==LayoutDirection.Rtl
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
        TextButton(enabled=page>0,onClick={page--},modifier=Modifier.semantics { contentDescription=prevLabel }) {
            Text(if(rtl) "›" else "‹",Modifier.clearAndSetSemantics {},fontSize=26.sp)
        }
        Text(if(page==ui.pages)stringResource(R.string.new_page) else stringResource(R.string.page,page+1))
        TextButton(enabled=page<ui.pages,onClick={page++},modifier=Modifier.semantics { contentDescription=nextLabel }) {
            Text(if(rtl) "‹" else "›",Modifier.clearAndSetSemantics {},fontSize=26.sp)
        }
    }
    repeat(ui.capacity/ui.columns+1) { row ->
        val dock=row==ui.capacity/ui.columns
        if(dock) Text(stringResource(R.string.dock),fontWeight=FontWeight.Medium)
        Row(Modifier.fillMaxWidth()) {
            repeat(if(dock) DOCK else ui.columns) { x ->
                val i=if(dock)x else DOCK+page*ui.capacity+row*ui.columns+x
                val tile=ui.home[i]
                val name=tile?.let {
                    if(it.id==CLOCK) stringResource(R.string.time)
                    else LocalInventory.current[it.id]?.label ?: it.title.ifEmpty { stringResource(R.string.unavailable) }
                } ?: stringResource(R.string.slot,i+1)
                Box(Modifier.weight(1f).height(56.dp).padding(3.dp).clip(RoundedCornerShape(13.dp))
                    .background(Color.White.copy(.12f)).semantics { contentDescription=name }.clickable {
                        ui.change(ui.home.move(ui.menuId,i,group,ui.activity.getString(R.string.folder)))
                        ui.leaveOverlays()
                        ui.scope.launch { withFrameNanos { }; ui.go(if(dock)0 else page) }
                    },contentAlignment=Alignment.Center) {
                    if(tile!=null) Face(tile,42.dp) else Text("+",color=Color.White.copy(.6f))
                }
            }
        }
    }
    Line(R.string.cancel) { ui.back() }
}

@Composable
private fun ThemeStrip(look:Look,savedWall:String,isHidden:Boolean,update:(Preset,Boolean)->Unit) {
    val palette=Preset.forWall(look.wall)
    val defaultGroup=remember(savedWall) {
        Preset.entries.firstOrNull { it.wall == savedWall }?.group ?: ThemeGroup.Studio
    }
    var wallpaperOnly by remember { mutableStateOf(false) }
    // Undo can change the saved collection while the warm or retained slot is hidden.
    // Previewing a different wallpaper must not reset the user's tab.
    var group by remember(defaultGroup) { mutableStateOf(defaultGroup) }
    LaunchedEffect(isHidden,defaultGroup) {
        if(isHidden) {
            if(wallpaperOnly) wallpaperOnly=false
            if(group!=defaultGroup) group=defaultGroup
        }
    }
    val cards=remember(group) { Preset.entries.filter { it.group==group } }
    val images=rememberThemeThumbnails(cards)
    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
        itemVerticalAlignment=Alignment.CenterVertically) {
        Text(stringResource(R.string.themes),Modifier.semantics { heading() },
            fontWeight=FontWeight.SemiBold,fontSize=17.sp)
        Row(Modifier.clip(RoundedCornerShape(14.dp)).toggleable(wallpaperOnly,role=Role.Checkbox) {
            wallpaperOnly=it
        }.heightIn(min=48.dp).padding(horizontal=4.dp),
            horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(stringResource(R.string.wall_only),fontSize=13.sp,color=Color.White.copy(.85f))
            Box(Modifier.size(17.dp).background(if(wallpaperOnly) palette.accent else Color.Transparent,RoundedCornerShape(5.dp))
                .border(1.4.dp,if(wallpaperOnly) palette.accent else Color.White.copy(.62f),RoundedCornerShape(5.dp)),
                contentAlignment=Alignment.Center) {
                if(wallpaperOnly) Tick(Color.Black)
            }
        }
    }
    val largeFont=LocalDensity.current.fontScale>1.25f
    Row(Modifier.fillMaxWidth().selectableGroup().clip(RoundedCornerShape(18.dp))
        .background(Color.Black.copy(.2f)).padding(horizontal=3.dp)) {
        ThemeGroup.entries.forEach { section ->
            val active=section==group
            val fill=animateColorAsState(if (active) Color.White.copy(.2f) else Color.Transparent,
                tween(140),label="collection")
            // Leave room for the longest tab at 320 dp with enlarged text.
            val wide=section==ThemeGroup.Classics && largeFont
            Box(Modifier.weight(if(wide)1.17f else 1f).clip(RoundedCornerShape(16.dp))
                .selectable(active,role=Role.Tab) { group=section }
                .heightIn(min=48.dp).padding(vertical=4.dp),contentAlignment=Alignment.Center) {
                Box(Modifier.matchParentSize().drawBehind {
                    if(fill.value.alpha>0f) drawRoundRect(fill.value,cornerRadius=CornerRadius(15.dp.toPx()))
                })
                Text(stringResource(section.label),Modifier.padding(horizontal=3.dp,vertical=6.dp),
                    maxLines=1,autoSize=TabAutoSize,
                    fontWeight=if(active) FontWeight.SemiBold else FontWeight.Medium,
                    color=Color.White.copy(if(active)1f else .78f),textAlign=TextAlign.Center)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top=6.dp).selectableGroup(),
        horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        cards.forEach { preset ->
            val chosen=if(wallpaperOnly) look.wall==preset.wall else preset.matches(look)
            val thumb=images[preset]
            Column(Modifier.weight(1f).selectable(chosen,role=Role.RadioButton) {
                update(preset,wallpaperOnly)
            },horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().heightIn(max=160.dp).aspectRatio(2f/3f)
                    .clip(CardShape)
                    .then(if(thumb==null) Modifier.background(preset.shade) else Modifier)
                    .border(if(chosen) 2.dp else .8.dp,if(chosen) preset.accent else Color.White.copy(.25f),CardShape)) {
                    thumb?.let { Image(it,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop) }
                    if(chosen) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(20.dp)
                        .background(preset.accent,CircleShape),contentAlignment=Alignment.Center) { Tick(Color.Black) }
                }
                val name=stringResource(preset.label)
                // Allow wrapping at word boundaries for large accessibility text.
                val lines=if ('-' in name || ' ' in name) 2 else 1
                Text(name,Modifier.padding(top=6.dp,bottom=2.dp),
                    autoSize=CardAutoSize,maxLines=lines,lineHeight=16.sp,
                    fontWeight=if(chosen) FontWeight.Bold else FontWeight.Medium,
                    color=if(chosen) preset.accent else Color.White,textAlign=TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Tick(color:Color) {
    Canvas(Modifier.size(12.dp)) {
        val w=size.width
        val joint=Offset(w*.4f,w*.74f)
        drawLine(color,Offset(.13f*w,.47f*w),joint,.16f*w,StrokeCap.Round)
        drawLine(color,joint,Offset(w*.88f,w*.24f),.16f*w,StrokeCap.Round)
    }
}

@Composable
private fun Customize(hidden:State<Boolean>?) {
    val ui=LocalSession.current
    val saved=ui.home.look
    val currentSaved by rememberUpdatedState(saved)
    var previous by remember(saved) { mutableStateOf(saved) }
    // Opening copies the saved look into the draft. Equal values can reuse
    // the precomposed controls. Retain the last selection during dismissal.
    val look by remember(ui,saved) { derivedStateOf(structuralEqualityPolicy()) { ui.draft ?: previous } }
    SideEffect { previous=look }
    val scrollState=rememberScrollState()
    val scope=rememberCoroutineScope()
    var pending by remember { mutableStateOf<Job?>(null) }
    val drafts = remember { mutableSetOf<String>() }
    DisposableEffect(ui) {
        onDispose { drafts.forEach(ui.model::discardDraft) }
    }
    LaunchedEffect(ui.panel) {
        if(ui.panel!=Panel.Customize) pending?.cancel()
    }
    val isHidden=hidden?.value==true
    LaunchedEffect(isHidden) {
        if(isHidden) {
            if(previous!=currentSaved) previous=currentSaved
            if(scrollState.value!=0) scrollState.scrollTo(0)
            if(drafts.isNotEmpty()) {
                drafts.toList().forEach(ui.model::discardDraft)
                drafts.clear()
            }
        }
    }
    LaunchedEffect(look.wall) {
        for (old in drafts.toList()) if (old != look.wall) {
            ui.model.discardDraft(old)
            drafts.remove(old)
        }
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri:Uri? ->
        if(uri!=null && ui.draft!=null) {
            pending?.cancel()
            pending=scope.launch {
                try {
                    val path=importPhoto(ui.activity,uri)
                    val current=ui.draft
                    when {
                        path == null -> if(ui.panel == Panel.Customize && ui.draft != null) ui.model.message(R.string.photo_error)
                        current == null || ui.panel != Panel.Customize -> ui.model.discardDraft(path)
                        else -> {
                            drafts.add(path)
                            ui.draft=current.copy(wall=path)
                        }
                    }
                } finally {
                    if(pending===currentCoroutineContext()[Job]) pending=null
                }
            }
        }
    }
    val accent=Preset.forWall(look.wall).accent
    val largeText=LocalDensity.current.fontScale > 1.25f
    Column(Modifier.padding(start=16.dp,end=16.dp,top=8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                TextButton(onClick={
                    if(ui.panel==Panel.Customize && !ui.themePreview) {
                        pending?.cancel()
                        ui.back()
                    }
                },contentPadding=PaddingValues(horizontal=4.dp)) {
                    Text(stringResource(R.string.cancel),color=Color.White,maxLines=1,
                        autoSize=ActionAutoSize)
                }
            }
            Box(Modifier.weight(if(largeText)1.2f else 1.5f),contentAlignment=Alignment.Center) {
                Row(Modifier.clip(CircleShape).clickable(role=Role.Button) {
                    if(ui.panel==Panel.Customize && ui.draft!=null) ui.themePreview=true
                }
                    .heightIn(min=48.dp).padding(vertical=5.dp)
                    .background(Color.White.copy(.13f),CircleShape).padding(horizontal=10.dp,vertical=7.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    if (!largeText) Spacer(Modifier.size(18.dp,14.dp).drawWithCache {
                        val w=size.width
                        val h=size.height
                        val eye=Path().apply {
                            moveTo(.04f*w,h/2)
                            cubicTo(.28f*w,-.19f*h,.72f*w,-.19f*h,.96f*w,h/2)
                            cubicTo(.72f*w,1.19f*h,.28f*w,1.19f*h,.04f*w,h/2)
                            close()
                        }
                        val stroke=androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx())
                        val pupil=.18f*h
                        onDrawBehind {
                            drawPath(eye,Color.White,style=stroke)
                            drawCircle(Color.White,pupil)
                        }
                    })
                    Text(stringResource(R.string.preview_theme),fontWeight=FontWeight.SemiBold,
                        autoSize=ActionAutoSize,maxLines=1,textAlign=TextAlign.Center)
                }
            }
            Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd) {
                TextButton(enabled=pending==null,onClick={
                    val current=ui.draft
                    if(current!=null && pending==null && ui.panel==Panel.Customize && !ui.themePreview) {
                        ui.change(ui.home.copy(look=current))
                        ui.back()
                    }
                },
                    colors=ButtonDefaults.textButtonColors(contentColor=accent),
                    contentPadding=PaddingValues(horizontal=6.dp)) {
                    if(pending==null) Text(stringResource(R.string.done),fontWeight=FontWeight.Bold,
                        autoSize=ActionAutoSize,maxLines=1)
                    else CircularProgressIndicator(Modifier.size(18.dp),color=accent,strokeWidth=2.dp)
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(.10f)))
        // Keep the scroll position in the standard placement layer. Stretch
        // overscroll rendered a screen-sized texture even at the two stops.
        Column(Modifier.weight(1f,fill=false)
            .padding(bottom=14.dp)
            .clip(RoundedCornerShape(bottomStart=20.dp,bottomEnd=20.dp))
            .verticalScroll(scrollState,overscrollEffect=null)
            .padding(top=6.dp,bottom=10.dp),
            verticalArrangement=Arrangement.spacedBy(5.dp)) {
            ThemeStrip(look,saved.wall,isHidden) { preset,wallpaperOnly ->
                pending?.cancel()
                pending=null
                ui.editDraft { if(wallpaperOnly) it.copy(wall=preset.wall) else preset.applyTo(it) }
            }
            IconOptions(look)
            Line(R.string.photo,look.wall.startsWith("sky-")) {
                if (ui.panel==Panel.Customize && ui.draft!=null && !ui.themePreview && pending==null) runCatching {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }.onFailure { ui.model.message(R.string.photo_error) }
            }
            Text(stringResource(R.string.private_import),Modifier.padding(horizontal=8.dp,vertical=3.dp),
                fontSize=12.sp,lineHeight=16.sp,color=Color.White.copy(.82f))
            Row(horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                Box(Modifier.weight(1f)) { Line(R.string.reduce,look.reduced) { ui.editDraft { it.copy(reduced=!it.reduced) } } }
                Box(Modifier.weight(1f)) { Line(R.string.settings) {
                    if (ui.panel!=Panel.Customize || ui.themePreview || ui.draft==null) return@Line
                    pending?.cancel()
                    ui.draft=null
                    ui.panel=Panel.Settings
                } }
            }
        }
    }
}

@Composable
private fun IconOptions(look: Look) {
    val ui=LocalSession.current
    val accent=Preset.forWall(look.wall).accent
    Text(stringResource(R.string.styles),Modifier.padding(top=8.dp,bottom=4.dp),fontWeight=FontWeight.SemiBold,fontSize=17.sp)
    val preview=LocalInventory.current.values.firstOrNull()
    // Keep the four icon samples together as the sheet slides. This short
    // row contains filtered bitmaps, path clips and several gradient rims.
    // The scroll viewport and its other controls stay out of this texture.
    val lowRam=remember { ui.activity.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice }
    Row(Modifier.fillMaxWidth().selectableGroup().graphicsLayer {
        if(!lowRam && size.width*size.height<=320_000f && size.maxDimension<=2048f)
            compositingStrategy=CompositingStrategy.Offscreen
    },horizontalArrangement=Arrangement.spacedBy(4.dp)) {
        Finish.entries.forEachIndexed { index,style ->
            val active=look.style==style
            val bg=animateColorAsState(Color.White.copy(if(active).22f else .04f),label="selection")
            Column(Modifier.weight(1f).clip(CardShape).drawBehind { drawRect(bg.value) }
                .selectable(active,role=Role.RadioButton) {
                    ui.editDraft { it.copy(style=style,iconSet=if(style==Finish.Tinted) it.iconSet else "") }
                }.padding(vertical=10.dp),
                horizontalAlignment=Alignment.CenterHorizontally) {
                ArtworkIcon(preview,41.dp,look.copy(style=style))
                Spacer(Modifier.height(5.dp))
                Text(stringResource(IconStyleLabels[index]),textAlign=TextAlign.Center,
                    autoSize=StyleAutoSize,maxLines=1,
                    color=if(active) accent else Color.White,
                    fontWeight=if(active) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
    if(look.style==Finish.Tinted) GlassSlider(look.hue,360,stringResource(R.string.hue),accent,rainbow=true) { hue ->
        ui.editDraft { it.copy(hue=hue, iconSet="") }
    }
    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        Box(Modifier.weight(1f)) { Line(R.string.labels,!look.large) { ui.editDraft { it.copy(large=false) } } }
        Box(Modifier.weight(1f)) { Line(R.string.large,look.large) { ui.editDraft { it.copy(large=true) } } }
    }
    val opacity=stringResource(R.string.opacity)
    Row(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=3.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text(opacity,Modifier.weight(1f),fontSize=15.sp,fontWeight=FontWeight.Medium)
        Text(stringResource(R.string.amount,look.opacity),fontSize=14.sp,color=accent)
    }
    GlassSlider(look.opacity,100,opacity,accent,enabled=!look.reduced) { opacity ->
        ui.editDraft { it.copy(opacity=opacity) }
    }
}

// Keep Material's adjustable semantics, keyboard and RTL handling, with a custom track and thumb.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlassSlider(value:Int, max:Int, label:String, accent:Color, enabled:Boolean=true,
                        rainbow:Boolean=false, change:(Int)->Unit) {
    Slider(value.toFloat(),{ change(it.roundToInt()) },Modifier.semantics { contentDescription=label }
        .alpha(if(enabled)1f else .42f),enabled=enabled,valueRange=0f..max.toFloat(),
        thumb={
            Box(Modifier.size(32.dp,27.dp).shadow(4.dp,CircleShape)
                .background(if(rainbow) Color.hsv(value.toFloat(),.66f,1f) else Color.White,CircleShape)
                .border(2.dp,Color.White,CircleShape))
        },track={
            Spacer(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).drawWithCache {
                val rainbowBrush=if(rainbow) Brush.horizontalGradient(
                    if(layoutDirection==LayoutDirection.Rtl) RainbowTonesRtl else RainbowTones
                ) else null
                onDrawBehind {
                    if(rainbowBrush!=null) drawRect(rainbowBrush) else {
                        drawRect(Color.White.copy(.22f))
                        val fillW=size.width*value/max
                        val left=if(layoutDirection==LayoutDirection.Rtl) size.width-fillW else 0f
                        drawRect(accent,topLeft=Offset(left,0f),size=Size(fillW,size.height))
                    }
                }
            })
        })
}
