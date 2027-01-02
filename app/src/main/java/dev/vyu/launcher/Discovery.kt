package dev.vyu.launcher

import android.content.pm.ApplicationInfo
import android.view.inputmethod.EditorInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

@Composable
internal fun SearchPrivacy(ui:Session) {
    val focus=LocalFocusManager.current
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if(ui.dismissSearchForPrivacy()) focus.clearFocus(force=true)
    }
}

// Let Compose fill EditorInfo first so its action, input type and other flags survive.
// This is a request to the keyboard, which ultimately controls its own learning.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PrivateTextInput(content:@Composable () -> Unit) {
    val interceptor=remember {
        PlatformTextInputInterceptor { request,next ->
            next.startInputMethod { info ->
                request.createInputConnection(info).also {
                    info.imeOptions=info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                }
            }
        }
    }
    InterceptPlatformTextInput(interceptor,content)
}

@Composable
fun Library() {
    val ui=LocalSession.current
    val context=LocalContext.current
    val apps=ui.model.inventory
    val other=stringResource(R.string.other)
    val groups=remember(apps,other) {
        apps.groupBy { ApplicationInfo.getCategoryTitle(context,it.category)?.toString() ?: other }
            .entries.sortedBy { if(it.key==other) Int.MAX_VALUE else -it.value.size }
    }
    // A retained library must not resize its grid for the Home keyboard.
    val reserved=keyboardSpace(ui.libraryQuery)
    // The category lives inside Library, outside the main panel stack.
    // Keep the underlying shortcuts drawn but out of accessibility traversal.
    val category=ui.category
    val access=if(category!=null) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier
    Column(Modifier.fillMaxSize().then(access).focusProperties {
        onEnter={ if(category!=null) cancelFocusChange() }
    }.focusGroup().padding(bottom=if(ui.libraryQuery) reserved else 0.dp)) {
        if(ui.libraryQuery) {
            Column(Modifier.fillMaxSize().padding(horizontal=20.dp)) {
                SearchField(ui.panel==Panel.None,library=true)
                Results()
            }
        } else {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                LazyVerticalGrid(GridCells.Adaptive(146.dp),Modifier.fillMaxSize(),
                    contentPadding=PaddingValues(start=20.dp,end=20.dp,top=18.dp,bottom=92.dp),
                    horizontalArrangement=Arrangement.spacedBy(20.dp),
                    verticalArrangement=Arrangement.spacedBy(19.dp)) {
                    items(groups,key={it.key}) { entry ->
                        val list=entry.value
                        Column(horizontalAlignment=Alignment.CenterHorizontally) {
                            Glass(Modifier.fillMaxWidth().aspectRatio(1f),32.dp,
                                dense=true,interactive=false,shadow=false,lightweight=true) {
                                val rows=if(list.size>2)2 else 1
                                Column(Modifier.fillMaxSize().padding(10.dp)) {
                                    repeat(rows) { row ->
                                        Row(Modifier.fillMaxWidth().weight(1f),horizontalArrangement=Arrangement.Center) {
                                            repeat(minOf(2,list.size-row*2)) { column ->
                                                val i=row*2+column
                                                val app=list[i]
                                                if(i==3 && list.size>4) {
                                                    Box(Modifier.weight(1f).fillMaxHeight()
                                                        .settlingTap(ui.pager,"#cat:${entry.key}") { ui.category=entry.key }
                                                        .clickable { ui.category=entry.key }
                                                        .semantics { contentDescription=entry.key },contentAlignment=Alignment.Center) {
                                                        Face(Tile("#preview",entry.key,list.drop(3).take(9).map { it.id }),
                                                            56.dp,lightweight=true)
                                                    }
                                                } else key(app.id) {
                                                    val anchor=remember { IconAnchor() }
                                                    Box(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription=app.label }
                                                        .settlingTap(ui.pager,app.id) { ui.launch(app,anchor.bounds) }
                                                        .combinedClickable(onLongClick={ui.popup(app.id)}) { ui.launch(app,anchor.bounds) },
                                                        contentAlignment=Alignment.Center) {
                                                        Box(Modifier.onPlaced { anchor.position=it }) {
                                                            ArtworkIcon(app,if(list.size==1)70.dp else 57.dp)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(entry.key,fontWeight=FontWeight.Medium,fontSize=13.sp,lineHeight=16.sp,
                                textAlign=TextAlign.Center,maxLines=2,overflow=TextOverflow.Ellipsis)
                        }
                    }
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent,Color.Black.copy(.35f))))
                    .padding(horizontal=20.dp,vertical=10.dp),
                    horizontalArrangement=Arrangement.spacedBy(10.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Glass(Modifier.weight(1f).heightIn(min=54.dp).clickable { ui.query=""; ui.libraryQuery=true },
                        28.dp,dense=true,interactive=false,shadow=false,lightweight=true) {
                        Row(Modifier.align(Alignment.Center).padding(12.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Magnifier(19.dp)
                            Text(stringResource(R.string.library),fontWeight=FontWeight.Medium)
                        }
                    }
                    val settings=stringResource(R.string.settings)
                    Glass(Modifier.size(54.dp).clickable { ui.panel=Panel.Settings }.semantics { contentDescription=settings },
                        27.dp,dense=true,interactive=false,shadow=false,lightweight=true) {
                        Canvas(Modifier.align(Alignment.Center).size(22.dp)) {
                            val w=size.width
                            repeat(3) { i ->
                                val y=w*(.17f+i*.33f)
                                val x=w*if(i==1) .68f else .32f
                                drawLine(Color.White,Offset(0f,y),Offset(x-w*.17f,y),w*.08f,StrokeCap.Round)
                                drawLine(Color.White,Offset(x+w*.17f,y),Offset(w,y),w*.08f,StrokeCap.Round)
                                drawCircle(Color.White,w*.105f,Offset(x,y),style=androidx.compose.ui.graphics.drawscope.Stroke(w*.075f))
                            }
                        }
                    }
                }
            }
        }
    }
    if(category!=null) {
        val list=groups.find { it.key==category }?.value.orEmpty()
        val done=remember { FocusRequester() }
        val inputMode=LocalInputModeManager.current
        LaunchedEffect(category) {
            if(inputMode.inputMode==InputMode.Keyboard) done.requestFocus()
        }
        LaunchedEffect(category,list.isEmpty()) {
            if(list.isEmpty()) ui.category=null
        }
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(.38f))
                .clickable(interactionSource=null,indication=null) { ui.category=null })
            Glass(Modifier.padding(24.dp).fillMaxWidth().fillMaxHeight(.74f).shieldTaps(),
                dense=true,interactive=false,shadow=false,cacheBacking=true) {
                Column(Modifier.padding(start=14.dp,end=14.dp,top=14.dp)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Text(category,Modifier.weight(1f).semantics { heading() },fontSize=20.sp,fontWeight=FontWeight.SemiBold)
                        TextButton(onClick={ ui.category=null },modifier=Modifier.focusRequester(done)) {
                            Text(stringResource(R.string.done))
                        }
                    }
                    LazyColumn(Modifier.weight(1f,fill=false).padding(bottom=14.dp)
                        .clip(RoundedCornerShape(bottomStart=18.dp,bottomEnd=18.dp))) {
                        items(list,key={it.id}) { app -> ResultRow(app) }
                    }
                }
            }
        }
    }
}

// WindowInsets.ime changes on every animation frame. Only resize a results
// list when the final keyboard height changes. Reserve the last height on
// reopen and release it if the IME stays closed (Back or hardware keyboard).
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun keyboardSpace(active:Boolean,shareReserved:Boolean=false):Dp {
    val ui=LocalSession.current
    val density=LocalDensity.current
    val target=WindowInsets.imeAnimationTarget
    val base=WindowInsets.systemBars.union(WindowInsets.displayCutout)
    var local by remember { mutableIntStateOf(0) }
    val reserved=if(shareReserved) ui.reservedImePx else local
    LaunchedEffect(active,shareReserved,density,target,base) {
        if(active) snapshotFlow {
            (target.getBottom(density)-base.getBottom(density)).coerceAtLeast(0)
        }.collectLatest { inset ->
            val current=if(shareReserved) ui.reservedImePx else local
            if(inset==0 && current>0) delay(420)
            if(shareReserved) ui.reservedImePx=inset else local=inset
        }
    }
    return with(density) { reserved.toDp() }
}

@Composable
fun SearchLayer(systemInset:Offset) {
    val ui=LocalSession.current
    val open=ui.panel==Panel.Search
    val reserved=keyboardSpace(open,shareReserved=true)
    val showResults by remember(ui) { derivedStateOf {
        ui.panel==Panel.Search || ui.progress>(if(ui.pulling) .12f else .15f)
    } }
    val guarded by remember(ui) { derivedStateOf {
        ui.panel==Panel.Search || (!ui.pulling && ui.progress>=.15f)
    } }
    val exitShield by remember(ui) { derivedStateOf {
        ui.panel!=Panel.Search && !ui.pulling && ui.progress>=.15f
    } }
    var populated by remember { mutableStateOf(false) }
    // Keep the prepared input field, but release the hidden results, their
    // icon references and the large result layer when Home loses focus.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { populated=false }
    LaunchedEffect(showResults) {
        if(!showResults) {
            populated=false
        } else if(!populated) {
            withFrameNanos { }
            if(showResults) populated=true
        }
    }
    val access=if(!open) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier
    val guard=if(guarded) Modifier.guardOverlay(Panel.Search) { ui.panel==Panel.Search } else Modifier
    Box(Modifier.fillMaxSize().then(access).then(guard).focusProperties {
        onEnter={ if(!open) cancelFocusChange() }
    }.focusGroup()) {
        if(open) Box(Modifier.matchParentSize().clickable(interactionSource=null,indication=null) { ui.search(false) })
        val anchor=remember(systemInset) { GlassPlane(systemInset) }
        Column(Modifier.align(Alignment.TopCenter).fillMaxSize()
            .padding(bottom=reserved)
            .graphicsLayer {
                val p=ui.progress
                translationY=(p-1f)*78.dp.toPx()
                alpha=p
                scaleX=.965f+.035f*p
                scaleY=scaleX
                transformOrigin=TransformOrigin(.5f,0f)
                compositingStrategy=CompositingStrategy.ModulateAlpha
            }.onPlaced { anchor.root=it },horizontalAlignment=Alignment.CenterHorizontally) {
            CompositionLocalProvider(LocalPlane provides anchor) {
                Column(Modifier.widthIn(max=660.dp).fillMaxSize().padding(horizontal=16.dp)) {
                    Box(Modifier.fillMaxWidth()) { SearchField(open) }
                    if(populated) Box(Modifier.graphicsLayer {
                        compositingStrategy=CompositingStrategy.ModulateAlpha
                        val p=ui.progress
                        alpha=((p-.22f)/.78f).coerceIn(0f,1f)
                    }) { Results(hideEmpty=LocalControls.current.hideBeforeTyping) }
                }
            }
        }
        if(exitShield) Box(Modifier.matchParentSize().clickable(interactionSource=null,indication=null) { })
    }
}

@Composable
private fun SearchField(active:Boolean,library:Boolean=false) {
    val ui=LocalSession.current
    // The retained Home field may receive a final edit as the keyboard disconnects.
    fun acceptingInput()=if(library) ui.libraryQuery && ui.panel==Panel.None else ui.panel==Panel.Search
    val focus=remember { FocusRequester() }
    val focusManager=LocalFocusManager.current
    val clear=stringResource(R.string.clear)
    val hint=stringResource(R.string.search)
    var focused by remember { mutableStateOf(false) }
    val text=if(library || active) ui.query else ui.displayQuery
    Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
        Glass(Modifier.weight(1f),28.dp,true,interactive=active) {
            Row(Modifier.fillMaxWidth().heightIn(min=54.dp).padding(start=16.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Magnifier(19.dp)
                PrivateTextInput {
                    BasicTextField(text,{ if(acceptingInput()) ui.query=it },Modifier.weight(1f).focusRequester(focus)
                        .onFocusChanged { focused=it.isFocused }.semantics {
                            contentDescription=hint
                        },enabled=active,textStyle=LocalTextStyle.current.copy(fontSize=17.sp,color=Color.White),singleLine=true,
                        keyboardOptions=KeyboardOptions(autoCorrectEnabled=false),
                        cursorBrush=SolidColor(if(text.isEmpty()) Color.Unspecified else Color.White),decorationBox={ field ->
                            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterStart) {
                                if(text.isEmpty()) {
                                    Text(hint,Modifier.padding(start=4.dp),color=Color.White.copy(.72f))
                                    if(active && focused) Box(Modifier.width(2.dp).height(21.dp).background(LocalPalette.current.accent,CircleShape))
                                }
                                field()
                            }
                        })
                }
                if(text.isNotEmpty()) Box(Modifier.size(48.dp)
                    .then(if(active) Modifier.clickable(role=Role.Button) { ui.query="" } else Modifier)
                    .clearAndSetSemantics {
                        contentDescription=clear
                        role=Role.Button
                    },contentAlignment=Alignment.Center) { Text("×",fontSize=25.sp) }
            }
        }
        Text(stringResource(R.string.cancel),Modifier
            .then(if(active) Modifier.clickable(interactionSource=null,indication=null) {
                focusManager.clearFocus()
                ui.back()
            } else Modifier)
            .padding(top=14.dp,bottom=14.dp,start=12.dp),fontSize=15.sp,fontWeight=FontWeight.Medium)
    }
    LaunchedEffect(active) {
        if(active && acceptingInput()) focus.requestFocus()
    }
}

@Composable
private fun Results(hideEmpty:Boolean=false) {
    val ui=LocalSession.current
    val activeQuery=if(ui.panel==Panel.Search || ui.libraryQuery) ui.query else ui.displayQuery
    if(hideEmpty && activeQuery.isBlank()) {
        Text(stringResource(R.string.type_to_find),Modifier.fillMaxWidth().padding(top=44.dp),
            color=Color.White.copy(.86f),fontSize=16.sp,textAlign=TextAlign.Center)
        return
    }
    val index=ui.model.catalog.search
    val list=remember(activeQuery,index) { index.ranked(activeQuery) }
    val state=rememberLazyListState()
    LaunchedEffect(activeQuery,ui.panel==Panel.Search) {
        if((ui.panel==Panel.Search || ui.libraryQuery) &&
            (state.firstVisibleItemIndex>0 || state.firstVisibleItemScrollOffset!=0)) state.scrollToItem(0)
    }
    if (list.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(top=60.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Text(stringResource(R.string.no_results),fontSize=22.sp,fontWeight=FontWeight.SemiBold)
            Text(stringResource(R.string.try_again),fontSize=14.sp,textAlign=TextAlign.Center)
        }
    } else Glass(Modifier.fillMaxWidth().padding(bottom=10.dp).shieldTaps(),
        28.dp,true,interactive=false,shadow=false,cacheBacking=true) {
        LazyColumn(Modifier.fillMaxWidth().padding(vertical=8.dp).clip(RoundedCornerShape(20.dp)),
            state,contentPadding=PaddingValues(vertical=2.dp)) {
            items(list,key={it.id}) { app ->
                ResultRow(app)
            }
        }
    }
}

@Composable
private fun ResultRow(app:App) {
    val ui=LocalSession.current
    val anchor=remember { IconAnchor() }
    val canAdd=app.id !in ui.home.placedIds
    val action=stringResource(if(canAdd)R.string.add else R.string.more)
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClick={ui.popup(app.id)}) { ui.launch(app,anchor.bounds) }
        .padding(start=13.dp,end=5.dp,top=5.dp,bottom=5.dp),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.onPlaced { anchor.position=it }) { ArtworkIcon(app,46.dp) }
        Text(app.label,Modifier.weight(1f).padding(horizontal=14.dp),maxLines=2,overflow=TextOverflow.Ellipsis)
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(role=Role.Button) {
            if(canAdd) ui.addShortcut(app) else ui.popup(app.id)
        }.clearAndSetSemantics {
            contentDescription=action
            role=Role.Button
        },contentAlignment=Alignment.Center) {
            Text(if(canAdd)"+" else "•••",fontSize=if(canAdd)25.sp else 14.sp,color=LocalPalette.current.accent)
        }
    }
}
