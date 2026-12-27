package dev.vyu.launcher

import android.text.format.DateFormat
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import java.util.Date

// Restrict caption invalidation to changes in background contrast.
internal enum class Print { Regular, Dark, Paper }
internal fun printFor(wall:String)=when {
    wall==Preset.Koi.wall -> Print.Paper
    Preset.forWall(wall).group==ThemeGroup.Studio -> Print.Dark
    else -> Print.Regular
}
internal val LocalPrint=compositionLocalOf { Print.Regular }
internal val LocalPrintState=staticCompositionLocalOf<State<Print>> { mutableStateOf(Print.Regular) }
internal val LocalPlate=compositionLocalOf<Plate?> { null }
internal val LocalPlateState=staticCompositionLocalOf<State<Plate?>> { mutableStateOf(null) }
// Exact half-width corners can select a different clip program on the M32.
// Keep the same round-rect path as the other Studio presets. The inset is a
// fraction of a physical pixel, independent of density or miniature size.
private val discOutline=RoundedCornerShape(object:CornerSize {
    override fun toPx(shapeSize:Size,density:Density) =
        (kotlin.math.floor(shapeSize.minDimension)*.5f - 1f/16f).coerceAtLeast(0f)
})
internal val Plate.shape get()=if(radius==50) discOutline else RoundedCornerShape(radius)

private val MiniMask=RoundedCornerShape(29)
private val mask=GenericShape { s,_ ->
    val w=s.width
    val h=s.height
    moveTo(w*.5f,0f)
    cubicTo(w*.94f,0f,w,h*.06f,w,h*.5f)
    cubicTo(w,h*.94f,w*.94f,h,w*.5f,h)
    cubicTo(w*.06f,h,0f,h*.94f,0f,h*.5f)
    cubicTo(0f,h*.06f,w*.06f,0f,w*.5f,0f)
    close()
}

private val iconBorder=Brush.verticalGradient(listOf(
    Color.White.copy(.56f),Color.White.copy(.06f),Color.Black.copy(.13f)
))
private val iconLight=Brush.linearGradient(
    0f to Color.White.copy(.52f),.28f to Color.White.copy(.08f),
    .65f to Color.Transparent,1f to Color.White.copy(.28f)
)
private val iconShine=Brush.linearGradient(
    0f to Color.White.copy(.95f),.42f to Color.White.copy(.12f),
    .66f to Color.White.copy(.04f),1f to Color.White.copy(.82f)
)

@Composable
fun PressHint(ui:Session) {
    val plateState=LocalPlateState.current
    Spacer(Modifier.fillMaxSize().graphicsLayer {}.drawWithCache {
        val bounds=ui.pressHint
        val shape=plateState.value?.shape ?: mask
        val outline=bounds?.let { shape.createOutline(it.size,layoutDirection,this) }
        onDrawBehind {
            if(bounds!=null && outline!=null) translate(bounds.left,bounds.top) {
                drawOutline(outline,Color.Black.copy(alpha=ui.hintAlpha))
            }
        }
    })
}

@Composable
fun Magnifier(size:Dp) {
    val paletteState=LocalPaletteState.current
    Canvas(Modifier.size(size)) {
        val ink=paletteState.value.accent
        val w=this.size.width
        drawCircle(ink,w*.31f,Offset(w*.4f,w*.4f),style=Stroke(w*.12f))
        drawLine(ink,Offset(w*.63f,w*.63f),Offset(w*.93f,w*.93f),w*.14f,StrokeCap.Round)
    }
}

// One paint set per finish, shared by Home, miniatures, Library and Search.
// The only per-app variation is contrast extraction for two-tone legacy art.
internal class IconFinish(val style:Finish, hue:Int, reduced:Boolean, opacity:Int, plate:Plate?) {
    val matte=plate!=null
    val plateShape=plate?.shape
    private val ink=plate?.ink ?: if(style==Finish.Tinted) Color.hsv(hue.toFloat(),.74f,1f) else Color.White
    val base=when(style) {
        Finish.Dark -> Color(0xff181a22)
        Finish.Clear -> if(reduced) Color(0xff283552) else Color(0x40102244)
        Finish.Tinted -> plate?.paper ?: Color.hsv(hue.toFloat(),.23f,.145f)
        Finish.Default -> Color.Transparent
    }
    val glass=Color(0xff061129).copy(alpha=opacity/100f*.60f)
    val rim=style==Finish.Clear && !reduced
    private val mono=if(style==Finish.Default) null else ColorFilter.tint(ink)
    private val legacy=if(style==Finish.Default) null else {
        val m=FloatArray(20)
        val clear=style==Finish.Clear
        for(i in 0..2) {
            if(style==Finish.Dark) {
                m[5*i+i]=.86f
                for(k in 0..2) m[5*i+k]-=.17f
                m[5*i+4]=14f
            } else {
                // Preserve tonal detail even on reversed (dark-on-light) plates.
                val paper=if(!matte) 0f else when(i) { 0 -> base.red; 1 -> base.green; else -> base.blue }
                val channel=-paper + when(i) { 0 -> ink.red; 1 -> ink.green; else -> ink.blue }
                m[5*i]=.22f*channel; m[5*i+1]=.67f*channel; m[5*i+2]=.11f*channel
                m[5*i+4]=if(matte) 255f*paper else if(clear) 30f else 8f
            }
        }
        m[18]=if(clear).82f else 1f
        ColorFilter.colorMatrix(ColorMatrix(m))
    }
    private val filters=HashMap<IconTones,ColorFilter>()
    fun filter(art:Artwork):ColorFilter? {
        if(style==Finish.Default) return null
        if(art.mono!=null) return mono
        val tone=art.tones ?: return legacy
        if(style==Finish.Dark) return legacy
        filters[tone]?.let { return it }
        // Use luminance contrast as alpha, preserving antialiased edges.
        val factor=285f/(tone.ink-tone.plate)
        val result=ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
            0f,0f,0f,0f,255f*ink.red,
            0f,0f,0f,0f,255f*ink.green,
            0f,0f,0f,0f,255f*ink.blue,
            .22f*factor,.67f*factor,.11f*factor,0f,-tone.plate*factor
        )))
        if(filters.size<128) filters[tone]=result
        return result
    }
}

// Read the finish at draw time only. Wallpaper, privacy and label changes
// leave it intact, and switching finish never starts a transition per icon.
internal val LocalIconFinish=staticCompositionLocalOf<State<IconFinish>> { error("No icon finish") }

@Composable
internal fun rememberIconFinish(look:Look):State<IconFinish> {
    val style=look.style
    val hue=if(style==Finish.Tinted) look.hue else 0
    val reduced=style==Finish.Clear && look.reduced
    val opacity=if(style==Finish.Clear) look.opacity else 0
    val plate=look.plate
    return rememberUpdatedState(remember(style,hue,reduced,opacity,plate) { IconFinish(style,hue,reduced,opacity,plate) })
}

@Composable
fun ArtworkIcon(app:App?,size:Dp) = ArtworkIcon(app,size,LocalIconFinish.current)

@Composable
internal fun ArtworkIcon(app:App?,size:Dp,preview:Look) = ArtworkIcon(app,size,rememberIconFinish(preview))

@Composable
private fun ArtworkIcon(app:App?,edge:Dp,finish:State<IconFinish>) {
    val catalog=LocalApps.current
    val art=remember(app,catalog) { mutableStateOf(app?.let(catalog::cached)) }
    val needsLoad=remember(app,catalog) { art.value==null && app!=null }
    if(needsLoad && app!=null) LaunchedEffect(app,catalog) {
        if(art.value==null) art.value=catalog.icon(app)
    }
    // A miniature is only 14–24 dp. Use the hardware round-rect path there
    // instead of a separate Bézier clip and border for every child in a folder.
    // Changing Studio ink should update the existing clip and drawing, not
    // recompose and remeasure every miniature in every visible folder.
    val standardShape=if(edge<30.dp) MiniMask else mask
    Box(Modifier.size(edge).graphicsLayer {
        clip=true
        shape=finish.value.plateShape ?: standardShape
    }.drawWithCache {
        val side=size.minDimension.toInt()
        val target=IntSize(side,side)
        val start=IntOffset((size.width.toInt()-side)/2,(size.height.toInt()-side)/2)
        // Only the standard finishes use the rim or border below.
        val outline=standardShape.createOutline(size,layoutDirection,this)
        // Draw both rims directly inside the existing clip. Generic-shape
        // Modifier.border otherwise rasterizes another mask per miniature.
        val frame=Stroke(kotlin.math.ceil(.65.dp.toPx())*2)
        val rim=Stroke(kotlin.math.ceil(1.dp.toPx())*2)
        onDrawBehind {
            val artwork=art.value
            if(artwork==null) drawRect(Color.White.copy(.13f))
            else {
                val paint=finish.value
                if(paint.base.alpha<1f) drawRect(Color.White.copy(.13f))
                if(paint.style!=Finish.Default) drawRect(paint.base)
                if(paint.style==Finish.Clear) {
                    drawRect(paint.glass)
                    drawRect(iconLight)
                }
                val bitmap=if(paint.style!=Finish.Default) artwork.monoImage ?: artwork.fullImage else artwork.fullImage
                drawImage(bitmap,dstOffset=start,dstSize=target,colorFilter=paint.filter(artwork))
                if(paint.rim) drawOutline(outline,iconShine,style=rim)
            }
            if(!finish.value.matte) drawOutline(outline,iconBorder,style=frame)
        }
    }) {
        if(app==null) Text("?",Modifier.align(Alignment.Center),fontWeight=FontWeight.Bold)
    }
}

@Composable
fun Face(tile:Tile,size:Dp) {
    val catalog=LocalInventory.current
    when {
        tile.id==CLOCK -> ClockFace(size)
        tile.folder -> {
            val plate=LocalPlateState.current.value
            Glass(Modifier.size(size),size*((plate?.radius ?: 29)/100f),
                clipShape=if(plate?.radius==50) discOutline else null) {
                val count = tile.children.size
                val compact = count <= 4
                val columns = if (compact) 2 else 3
                val rows = if (!compact) 3 else (count + 1) / 2
                val gap = size * if (compact) .055f else .037f
                val mini = size * if (compact) .35f else .23f
                Column(Modifier.align(Alignment.Center), verticalArrangement=Arrangement.spacedBy(gap),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    repeat(rows) { y ->
                        Row(horizontalArrangement=Arrangement.spacedBy(gap)) {
                            repeat(if (count == 1) 1 else columns) { x ->
                                val id = tile.children.getOrNull(y * columns + x)
                                if (id == null) Spacer(Modifier.size(mini)) else ArtworkIcon(catalog[id],mini)
                            }
                        }
                    }
                }
            }
        }
        else -> ArtworkIcon(catalog[tile.id],size)
    }
}

@Composable
private fun ClockFace(size:Dp) {
    val context=LocalContext.current
    var active by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { active=true; onPauseOrDispose { active=false } }
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(active) {
        while(active) { now=Date(); delay(60000-System.currentTimeMillis()%60000) }
    }
    val time=DateFormat.getTimeFormat(context).format(now)
    val date=DateFormat.format("EEE d",now).toString()
    Glass(Modifier.size(size).semantics { contentDescription="$time, $date" },size*.3f,true) {
        Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally) {
            Text(date,fontSize=10.sp,color=LocalPaletteState.current.value.accent,maxLines=1)
            Text(time,fontSize=if(time.length>5)11.sp else 15.sp,fontWeight=FontWeight.Bold,maxLines=1,
                autoSize=androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize=7.sp,maxFontSize=15.sp,stepSize=1.sp))
        }
    }
}

@Composable
fun Cell(
    slot:Int,tile:Tile?,modifier:Modifier,dock:Boolean=false,nested:Boolean=false,
    reveal:State<Float>?=null,compactPreview:Boolean=false,
    pager:androidx.compose.foundation.pager.PagerState=LocalSession.current.pager
) {
    val ui=LocalSession.current
    val look=LocalControls.current
    val anchor=remember { IconAnchor() }
    val key=if(nested) "nested:${tile?.id}" else "slot:$slot"
    
    DisposableEffect(key) { onDispose { ui.hits.remove(key) } }
    val highlight by remember(slot,nested) { derivedStateOf { ui.drag?.over==slot && !nested && ui.drag!=null } }
    val grouping by remember(slot) { derivedStateOf { highlight && ui.drag?.grouping==true } }
    val dragged by remember(tile?.id) { derivedStateOf { tile!=null && ui.drag?.id==tile.id } }
    val base=modifier.onPlaced {
        ui.hits[key]=Hit(tile?.id,it,slot,nested,anchor)
    }.then(if (highlight) Modifier.border(2.dp,Color.White,RoundedCornerShape(24.dp))
        .background(Color.White.copy(.19f),RoundedCornerShape(24.dp)) else Modifier)
    if(tile==null) { Box(base); return }
    key(tile.id) {
        val app=LocalInventory.current[tile.id]
        val title=when {
            tile.folder -> tile.title
            tile.id==CLOCK -> stringResource(R.string.time)
            else -> app?.label ?: stringResource(R.string.unavailable)
        }
        val pressed by remember(key) { derivedStateOf { ui.pressed==key } }
        val scale=animateFloatAsState(when {
            grouping -> 1.13f
            highlight -> .83f
            pressed -> .943f
            else -> 1f
        },when {
            pressed -> tween(Design.press,easing=LinearOutSlowInEasing)
            ui.cancelledPress==key && !highlight -> snap()
            else -> Design.release
        },label="touch")
        val menu=stringResource(R.string.more)
        val edit=stringResource(R.string.edit)
        val move=stringResource(R.string.move)
        val open={ ui.open(tile,anchor.bounds,anchor.rootBounds) }
        BoxWithConstraints(base.semantics(mergeDescendants=true) {
            contentDescription=title
            customActions=listOf(CustomAccessibilityAction(menu) { ui.popup(tile.id); true },
                CustomAccessibilityAction(edit) { ui.editing=true; true },
                CustomAccessibilityAction(move) { ui.menuId=tile.id; ui.panel=Panel.Move; true })
        }.settlingTap(pager,tile.id,open).clickable(interactionSource=null,indication=null,onClick=open),
            contentAlignment=Alignment.Center) {
            val show=!dock && !look.large
            val finish=LocalIconFinish.current
            val textHeight=if(show) with(LocalDensity.current) { Design.caption.toDp()*1.4f+4.dp } else 0.dp
            val icon=minOf(if(look.large)Design.large else Design.icon,maxWidth-6.dp,maxHeight-textHeight-3.dp).coerceAtLeast(32.dp)
            Column(Modifier.graphicsLayer {
                alpha=if(dragged) .18f else 1f
                scaleX=scale.value
                scaleY=scale.value
            },horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.size(icon).graphicsLayer {
                    val paint=finish.value
                    shape=paint.plateShape ?: mask
                    shadowElevation=(if(paint.matte) 1.dp else 3.dp).toPx()
                    val phase=reveal?.value ?: 1f
                    scaleX=1f+(1f-phase)*(if(compactPreview) 1f else .32f)
                    scaleY=scaleX
                    translationY=(1f-phase)*9.dp.toPx()
                }.onPlaced {
                    anchor.position=it
                }) {
                    Face(tile,icon)
                }
                if(show) {
                    Spacer(Modifier.height(4.dp))
                    Caption(title,slot,nested,reveal)
                }
            }
        }
    }
}

// Isolate ink/contrast updates from the measured icon and drag target.
@Composable
private fun Caption(title:String,slot:Int,nested:Boolean,reveal:State<Float>?) {
    val ui=LocalSession.current
    val print=if(nested) Print.Regular else LocalPrintState.current.value
    val paper=print==Print.Paper
    val studio=print!=Print.Regular
    val row=(slot-DOCK).mod(ui.capacity)/ui.columns
    val view=LocalViewport.current
    // The top of each Studio print is quiet. Protect captions
    // over the drawing itself on full pages and short screens.
    val busy=studio && (row>=3 || view.height<view.width*2)
    val backing=if(paper) Color(0xfffaf1df) else Color(0xff090c16)
    val caption=Modifier.graphicsLayer {
        alpha=(((reveal?.value ?: 1f)-.44f)/.56f).coerceIn(0f,1f)
    }.clearAndSetSemantics {}
    Text(title,if(busy) caption.background(backing.copy(.88f),CircleShape).padding(horizontal=4.dp) else caption,
        textAlign=TextAlign.Center, color=if(paper) Color(0xff211c18) else Color.White,
        fontSize=Design.caption,fontWeight=FontWeight.Medium,maxLines=1,overflow=TextOverflow.Ellipsis,
        style=androidx.compose.material3.LocalTextStyle.current.copy(shadow=if(paper || busy) null else
            Shadow(Color.Black.copy(.94f),Offset(0f,2f),7f)))
}
