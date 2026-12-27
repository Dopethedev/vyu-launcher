package dev.vyu.launcher

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch

@Composable
fun FolderLayer() {
    val ui=LocalSession.current
    val progress=remember { Animatable(0f) }
    val folder=ui.folder
    LaunchedEffect(folder?.id) {
        if(folder!=null) {
            ui.retainedFolder=folder
            progress.animateTo(1f,Design.expand)
        } else {
            progress.animateTo(0f,Design.settle)
            ui.retainedFolder=null
        }
    }
    if(folder!=null && folder!=ui.retainedFolder) SideEffect { ui.retainedFolder=folder }
    val tile=folder ?: ui.retainedFolder ?: return
    val phase=progress.asState()
    val source=ui.folderBounds
    val scope=rememberCoroutineScope()
    val pager=rememberPagerState { (tile.children.size+8)/9 }
    val focus=LocalFocusManager.current
    val hint=stringResource(R.string.rename)
    var name by remember(tile.id) { mutableStateOf(tile.title) }
    fun commit() {
        val updated=ui.home.rename(tile.id,name)
        if(updated!=ui.home) ui.change(updated)
        if(name.isBlank()) name=tile.title
        focus.clearFocus()
    }
    LaunchedEffect(folder==null) {
        if(folder==null) {
            focus.clearFocus()
            val current=ui.home[ui.home.find(tile.id)]
            if(current?.folder==true && name.isNotBlank() && name.trim()!=tile.title && tile.title==current.title) {
                commit()
            }
        }
    }
    androidx.activity.compose.BackHandler(folder!=null && ui.panel==Panel.None && ui.drag==null) {
        commit()
        ui.folder=null
    }
    val exit=if (folder==null) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().imePadding().then(exit)
        .guardOverlay(tile.id) { ui.folder?.id==tile.id && ui.panel==Panel.None },contentAlignment=Alignment.Center) {
        val density=LocalDensity.current
        val titleSpace=with(density) { (28.sp.toDp()*1.45f+28.dp).coerceAtLeast(64.dp) }
        val side=minOf(380.dp,maxWidth-44.dp,maxHeight-titleSpace).coerceAtLeast(164.dp)
        var center by remember { mutableStateOf(Offset.Zero) }
        val px=with(density){ side.toPx() }
        val plateRadius=LocalPlate.current?.radius ?: 29
        val openRatio=.128f
        val closedRatio=if(plateRadius==50) .5f-1f/(16f*px).coerceAtLeast(1f) else plateRadius/100f
        Box(Modifier.fillMaxSize().clickable(interactionSource=null,indication=null) { commit(); ui.folder=null })
        // Only the layer and lens read the animation clock. The cells keep their measured sizes.
        fun resolvedSource():Rect=if(!source.isEmpty) source else {
            val half=px*.09f
            Rect(center.x-half,center.y-half,center.x+half,center.y+half)
        }
        fun zoom(t:Float,s:Rect)=(t+(1f-t)*s.width/px).coerceAtLeast(.05f)
        Column(horizontalAlignment=Alignment.CenterHorizontally) {
            PrivateTextInput {
                BasicTextField(name,{ name=it.take(48) },Modifier.fillMaxWidth(.85f)
                    .graphicsLayer { alpha=phase.value }.semantics { contentDescription=hint },
                    textStyle=LocalTextStyle.current.copy(color=Color.White,fontWeight=FontWeight.SemiBold,
                        textAlign=TextAlign.Center,fontSize=28.sp),cursorBrush=SolidColor(Color.White),
                    singleLine=true,keyboardOptions=KeyboardOptions(autoCorrectEnabled=false,imeAction=ImeAction.Done),
                    keyboardActions=KeyboardActions(onDone={commit()}))
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.size(side).onPlaced { center=it.positionInRoot()+it.size.toSize().center }) {
                Glass(Modifier.fillMaxSize().graphicsLayer {
                    val t=phase.value
                    val s=resolvedSource()
                    scaleX=zoom(t,s)
                    scaleY=scaleX
                    translationX=(s.center.x-center.x)*(1f-t)
                    translationY=(s.center.y-center.y)*(1f-t)
                },side*openRatio,radiusScale={ 1f+((closedRatio/openRatio)-1f)*(1f-phase.value) },transform={
                    val t=phase.value
                    val s=resolvedSource()
                    val half=px*zoom(t,s)*.5f
                    val c=center+(s.center-center)*(1f-t)
                    Rect(c.x-half,c.y-half,c.x+half,c.y+half)
                }) {
                    HorizontalPager(pager,Modifier.fillMaxSize(),userScrollEnabled=ui.drag==null) { page ->
                        Column(Modifier.fillMaxSize().padding(
                            start=side*.05f,end=side*.05f,top=side*.065f,
                            bottom=if(pager.pageCount>1) 26.dp else side*.065f
                        )) {
                            repeat(3) { row ->
                                Row(Modifier.fillMaxWidth().weight(1f)) {
                                    repeat(3) { col ->
                                        val id=tile.children.getOrNull(page*9+row*3+col)
                                        if(id!=null) {
                                            // Map the larger miniature icons back to their actual Home
                                            // positions while the open folder keeps a 3 × 3 grid.
                                            val count=tile.children.size
                                            val index=row*3+col
                                            val dx=if(count<=4) {
                                                val previewX=if(count==1) .5f else .2975f+(index%2)*.405f
                                                previewX-(.2f+.3f*col)
                                            } else (1-col)*.033f
                                            val dy=if(count<=4) {
                                                val previewY=if(count<=2) .5f else .2975f+(index/2)*.405f
                                                previewY-(.21f+.29f*row)
                                            } else (1-row)*.023f
                                            Cell(ui.home.find(tile.id),Tile(id),
                                                Modifier.weight(1f).fillMaxHeight().graphicsLayer {
                                                    translationX=dx*(1f-phase.value)*px*(if(ui.rtl) -1f else 1f)
                                                    translationY=dy*(1f-phase.value)*px
                                                },nested=true,reveal=phase,compactPreview=count<=4,pager=pager)
                                        }
                                        else Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    if(pager.pageCount>1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom=2.dp),
                        horizontalArrangement=Arrangement.Center) {
                        repeat(pager.pageCount) { index ->
                            val active=pager.currentPage==index
                            Box(Modifier.size(32.dp,24.dp)
                                .clickable(role=Role.Tab) { scope.launch { pager.animateScrollToPage(index) } }
                                .clearAndSetSemantics {
                                    contentDescription=ui.activity.getString(R.string.page,index+1)
                                    selected=active
                                    role=Role.Tab
                                },contentAlignment=Alignment.Center) {
                                Box(Modifier.size(7.dp).background(Color.White.copy(if(active)1f else .38f),CircleShape))
                            }
                        }
                    }
                }
            }
        }
        // Block new taps on the title, page controls and background as one
        // unit. An in-flight drag still belongs to the original Home pointer.
        if (folder==null) Box(Modifier.matchParentSize().clickable(interactionSource=null,indication=null) { })
    }
}
