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
    androidx.activity.compose.BackHandler(folder!=null && ui.panel==Panel.None && ui.drag==null) {
        commit()
        ui.folder=null
    }
    val exit=if (folder==null) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(exit)
        .guardOverlay(tile.id) { ui.folder?.id==tile.id && ui.panel==Panel.None },contentAlignment=Alignment.Center) {
        val side=minOf(380.dp,maxWidth-44.dp,maxHeight-78.dp).coerceAtLeast(188.dp)
        var center by remember { mutableStateOf(Offset.Zero) }
        val px=with(LocalDensity.current){ side.toPx() }
        Box(Modifier.fillMaxSize().onGloballyPositioned { center=it.positionInRoot()+it.size.toSize().center }
            .clickable(interactionSource=null,indication=null) { commit(); ui.folder=null })
        PrivateTextInput {
            BasicTextField(name,{ name=it.take(48) },Modifier.offset(y=-(side/2+32.dp)).fillMaxWidth(.85f)
                .graphicsLayer { alpha=progress.value }.semantics { contentDescription=hint },
                textStyle=LocalTextStyle.current.copy(color=Color.White,fontWeight=FontWeight.SemiBold,
                    textAlign=TextAlign.Center,fontSize=28.sp),cursorBrush=SolidColor(Color.White),
                singleLine=true,keyboardOptions=KeyboardOptions(autoCorrectEnabled=false,imeAction=ImeAction.Done),
                keyboardActions=KeyboardActions(onDone={commit()}))
        }
        // Only the layer and lens read the animation clock. The cells keep their measured sizes.
        fun zoom(t:Float)=t+(1f-t)*source.width/px
        Glass(Modifier.size(side).graphicsLayer {
            val t=phase.value
            scaleX=zoom(t)
            scaleY=scaleX
            translationX=(source.center.x-center.x)*(1-t)
            translationY=(source.center.y-center.y)*(1-t)
        },side*.128f,radiusScale={ 1f+1.2656f*(1f-phase.value) },transform={
            val t=phase.value
            val half=px*zoom(t)*.5f
            val c=center+(source.center-center)*(1-t)
            Rect(c.x-half,c.y-half,c.x+half,c.y+half)
        }) {
            HorizontalPager(pager,Modifier.fillMaxSize(),userScrollEnabled=ui.drag==null) { page ->
                Column(Modifier.fillMaxSize().padding(horizontal=side*.05f,vertical=side*.065f)) {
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
                                            translationX=dx*(1-phase.value)*px
                                            translationY=dy*(1-phase.value)*px
                                        },nested=true,reveal=phase,compactPreview=count<=4)
                                }
                                else Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            if(pager.pageCount>1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom=9.dp),
                horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                repeat(pager.pageCount) { index ->
                    Box(Modifier.size(7.dp).background(Color.White.copy(if(pager.currentPage==index)1f else .38f),
                        CircleShape).clickable { scope.launch { pager.animateScrollToPage(index) } })
                }
            }
        }
        // Block new taps on the title, page controls and background as one
        // unit. An in-flight drag still belongs to the original Home pointer.
        if (folder==null) Box(Modifier.matchParentSize().clickable(interactionSource=null,indication=null) { })
    }
}
