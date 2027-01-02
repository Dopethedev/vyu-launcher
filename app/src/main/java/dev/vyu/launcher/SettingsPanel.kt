package dev.vyu.launcher

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch

private val softText = Color.White.copy(.79f)

@Composable
internal fun SettingsPanel() {
    val ui = LocalSession.current
    val activity = ui.activity
    val accent = LocalPalette.current.accent
    val home = ui.home
    val look = home.look
    var controls by remember { mutableStateOf(false) }
    BackHandler(controls && ui.panel==Panel.Settings) { controls=false }
    var held by remember { mutableStateOf(false) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    val scope = rememberCoroutineScope()
    var backupBusy by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<ReconciledBackup?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null || backupBusy) return@rememberLauncherForActivityResult
        backupBusy = true
        val snapshot = ui.home
        ui.scope.launch {
            try {
                val saved = exportBackupToUri(activity, uri, snapshot)
                ui.model.message(if (saved) R.string.backup_exported else R.string.backup_export_failed)
            } finally {
                backupBusy = false
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null || backupBusy) return@rememberLauncherForActivityResult
        if (ui.model.removingPhotos) {
            ui.model.message(R.string.backup_busy)
            return@rememberLauncherForActivityResult
        }
        backupBusy = true
        scope.launch {
            try {
                val decoded = importBackupFromUri(activity, uri)
                when {
                    decoded == null -> ui.model.message(R.string.backup_invalid)
                    ui.model.removingPhotos -> ui.model.message(R.string.backup_busy)
                    ui.panel == Panel.Settings ->
                        pendingRestore = reconcileBackup(decoded, ui.model.inventory, ui.capacity)
                }
            } finally {
                backupBusy = false
            }
        }
    }
    LifecycleResumeEffect(Unit) {
        held = activity.isDefaultHome()
        onPauseOrDispose { }
    }
    fun launchSettings(intent: Intent) {
        activity.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    fun openSettings(request: Intent, fallback: String? = null) {
        runCatching { launchSettings(request) }
            .recoverCatching { if (fallback != null) launchSettings(Intent(fallback)) else throw it }
            .recoverCatching {
                if (request.action != Settings.ACTION_SETTINGS) launchSettings(Intent(Settings.ACTION_SETTINGS))
                else throw it
            }
            .onFailure { ui.model.message(R.string.settings_error) }
    }
    fun requestRole(request: Intent) {
        if (request.action == Settings.ACTION_HOME_SETTINGS) {
            openSettings(request)
        } else {
            runCatching { chooser.launch(request) }
                .recoverCatching { launchSettings(Intent(Settings.ACTION_HOME_SETTINGS)) }
                .recoverCatching { launchSettings(Intent(Settings.ACTION_SETTINGS)) }
                .onFailure { ui.model.message(R.string.settings_error) }
        }
    }
    fun save(change: (Look) -> Look) {
        val current = ui.home
        ui.change(current.copy(look = change(current.look)))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top=12.dp,bottom=11.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(11.dp)) {
            if (controls) {
                val back = stringResource(R.string.privacy_back)
                Box(Modifier.size(48.dp).clip(CircleShape).semantics { contentDescription=back }
                    .clickable(role=Role.Button) { if (ui.panel==Panel.Settings) controls=false },contentAlignment=Alignment.Center) {
                    Canvas(Modifier.size(36.dp)) {
                        drawCircle(Color.White.copy(.12f))
                        val w=size.width
                        val flip=if (layoutDirection==LayoutDirection.Rtl) -1f else 1f
                        val tip=center-Offset(.086f*w*flip,0f)
                        for (dir in listOf(-1f,1f)) drawLine(Color.White,tip,center+Offset(.075f*w*flip,.165f*w*dir),.061f*w,StrokeCap.Round)
                    }
                }
            } else Image(painterResource(R.drawable.vyu),null,Modifier.size(37.dp))
            Text(stringResource(if(controls) R.string.privacy_controls else R.string.settings),Modifier.weight(1f).semantics { heading() },
                fontSize=22.sp,fontWeight=FontWeight.SemiBold,letterSpacing=(-.7).sp,
                maxLines=2,overflow=TextOverflow.Ellipsis)
            val done=stringResource(R.string.done)
            Box(Modifier.size(48.dp).clip(CircleShape).semantics { contentDescription=done }
                .clickable(role=Role.Button) { if (ui.panel==Panel.Settings) ui.back() },contentAlignment=Alignment.Center) {
                Canvas(Modifier.size(37.dp)) {
                    val w = size.width
                    drawCircle(accent)
                    drawLine(Color.Black,Offset(.28f*w,.52f*w),Offset(.43f*w,.66f*w),.063f*w,StrokeCap.Round)
                    drawLine(Color.Black,Offset(.43f*w,.66f*w),Offset(.73f*w,.345f*w),.063f*w,StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(.10f)))
        val scrollViewport=Modifier.weight(1f,fill=false)
            .padding(bottom=14.dp)
            .clip(RoundedCornerShape(bottomStart=20.dp,bottomEnd=20.dp))
        if (controls) {
            Column(scrollViewport.verticalScroll(rememberScrollState()).padding(top=10.dp,bottom=10.dp)) {
                PrivacyControls(ui,look)
            }
        } else Column(scrollViewport.verticalScroll(rememberScrollState()).padding(top=10.dp,bottom=10.dp)) {
            Connections(
                onWifi={ if (ui.panel==Panel.Settings) openSettings(Intent(Settings.ACTION_WIFI_SETTINGS)) },
                onBattery={ if (ui.panel==Panel.Settings) openSettings(Intent(Intent.ACTION_POWER_USAGE_SUMMARY), Settings.ACTION_BATTERY_SAVER_SETTINGS) }
            )
            Section(R.string.home_options) {
                Setting(R.string.customize, icon = { WallpaperSwatch() }) {
                    ui.leaveOverlays()
                    if(ui.pager.currentPage==ui.pages) ui.go(0)
                    ui.draft=ui.home.look
                    ui.panel=Panel.Customize
                }
                if (!ui.model.recovering) {
                    DividerLine()
                    Setting(R.string.organize) {
                        ui.leaveOverlays()
                        ui.panel=Panel.Organize
                    }
                }
                DividerLine()
                val hasClock = home.find(CLOCK) >= 0
                Setting(R.string.time,hasClock) {
                    ui.change(if (ui.home.find(CLOCK)>=0) ui.home.remove(CLOCK) else ui.home.add(CLOCK))
                }
                DividerLine()
                Setting(R.string.privacy_controls) { controls=true }
            }
            Section(R.string.appearance) {
                Setting(R.string.show_status,look.showStatus) { save { it.copy(showStatus=!it.showStatus) } }
                DividerLine()
                Setting(R.string.charging_animation,look.chargeAnimation) { save { it.copy(chargeAnimation=!it.chargeAnimation) } }
                DividerLine()
                Setting(R.string.reduce,look.reduced) { save { it.copy(reduced=!it.reduced) } }
            }
            if (!look.showStatus) Footnote(R.string.status_hint)
            Section(R.string.backup_section) {
                Setting(R.string.export_layout) {
                    if (backupBusy) return@Setting
                    runCatching { exportLauncher.launch(BACKUP_FILE_NAME) }
                        .onFailure { ui.model.message(R.string.backup_export_failed) }
                }
                DividerLine()
                Setting(R.string.import_layout) {
                    if (backupBusy) return@Setting
                    if (ui.model.removingPhotos) {
                        ui.model.message(R.string.backup_busy)
                        return@Setting
                    }
                    runCatching { importLauncher.launch(arrayOf("*/*")) }
                        .onFailure { ui.model.message(R.string.backup_open_failed) }
                }
            }
            Footnote(R.string.backup_hint)
            Section(R.string.device_controls) {
                if (!held) {
                    Setting(R.string.home) { requestRole(activity.homeRequest()) }
                    DividerLine()
                }
                if (held || android.os.Build.VERSION.SDK_INT >= 29) {
                    Setting(R.string.change) { openSettings(Intent(Settings.ACTION_HOME_SETTINGS)) }
                    DividerLine()
                }
                Setting(R.string.open_android) { openSettings(Intent(Settings.ACTION_SETTINGS)) }
            }
            if (ui.model.recovering) Footnote(R.string.read_failed)
            if (held) Footnote(R.string.is_home)
            Footnote(R.string.restore)
            Footnote(R.string.privacy)
        }
    }
    if (ui.panel == Panel.Settings) {
        pendingRestore?.let { preview ->
            val shortcutsText = pluralStringResource(
                R.plurals.backup_shortcuts, preview.shortcuts, preview.shortcuts
            )
            val foldersText = pluralStringResource(
                R.plurals.backup_folders, preview.folders, preview.folders
            )
            val summary = if (preview.folders > 0) {
                stringResource(R.string.organize_pair, shortcutsText, foldersText)
            } else {
                shortcutsText
            }
            AlertDialog(
                onDismissRequest = { pendingRestore = null },
                title = {
                    Text(
                        stringResource(R.string.backup_restore_title),
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(summary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            stringResource(
                                R.string.backup_restore_theme,
                                stringResource(preview.themeLabelRes)
                            ),
                            fontSize = 14.sp,
                            color = softText
                        )
                        if (preview.skippedApps > 0) {
                            Text(
                                pluralStringResource(
                                    R.plurals.backup_skipped,
                                    preview.skippedApps,
                                    preview.skippedApps
                                ),
                                fontSize = 14.sp,
                                lineHeight = 19.sp,
                                color = Color(0xffffd89c)
                            )
                        }
                        Text(
                            stringResource(R.string.backup_restore_undo),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = softText
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        pendingRestore = null
                        if (ui.model.removingPhotos) {
                            ui.model.message(R.string.backup_busy)
                            return@TextButton
                        }
                        if (ui.home != preview.layout) ui.change(preview.layout)
                        ui.editing = false
                        ui.model.message(R.string.backup_restored)
                        if (ui.panel == Panel.Settings) ui.back()
                        val capacity = ui.capacity.coerceAtLeast(1)
                        val newPages = (preview.layout.pagesSize + capacity - 1) / capacity
                        if (ui.pager.currentPage >= newPages) ui.go(0)
                    }) {
                        Text(
                            stringResource(R.string.backup_restore_action),
                            color = accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingRestore = null }) {
                        Text(stringResource(R.string.cancel), color = accent)
                    }
                },
                containerColor = Color(0xff132136)
            )
        }
    }
}

@Composable
private fun Connections(onWifi: () -> Unit, onBattery: () -> Unit) {
    val state by LocalStatus.current
    val accent = LocalPalette.current.accent
    val wifiTint = if (state.wifi == WifiLink.Connected) accent else Color(0xffbed2e4)
    val batteryTint = state.batteryColor(Color(0xffacecd6))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stack = maxWidth < 265.dp || LocalDensity.current.fontScale > 1.34f
        @Composable fun Wifi(modifier:Modifier) {
            DeviceCard(modifier, R.string.wifi, stringResource(state.wifi.label()),wifiTint,onWifi) {
                WifiMark(state.wifi, wifiTint, 28.dp)
            }
        }
        @Composable fun Battery(modifier:Modifier) {
            DeviceCard(modifier, R.string.battery, state.powerLabel(),batteryTint,onBattery) {
                BatteryMark(state,batteryTint,39.dp)
            }
        }
        if (stack) Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Wifi(Modifier.fillMaxWidth())
            Battery(Modifier.fillMaxWidth())
        } else Row(Modifier.height(IntrinsicSize.Max),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Wifi(Modifier.weight(1f).fillMaxHeight())
            Battery(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun DeviceCard(modifier: Modifier, title: Int, description: String, tint: Color,
                       action: () -> Unit, icon: @Composable () -> Unit) {
    val shape=RoundedCornerShape(23.dp)
    Column(modifier.clip(shape).background(Brush.linearGradient(listOf(tint.copy(.22f),
        tint.copy(.085f),tint.copy(.05f)))).border(.7.dp,tint.copy(.29f),shape)
        .clickable(role=Role.Button,onClick=action).padding(15.dp)) {
        Row(Modifier.fillMaxWidth().height(30.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.SpaceBetween) {
            icon()
            Canvas(Modifier.size(14.dp)) {
                val w=size.width
                scale(scaleX=if (layoutDirection==LayoutDirection.Rtl) -1f else 1f, scaleY=1f) {
                    val tip=Offset(.79f*w,.21f*w)
                    for(point in listOf(Offset(.21f*w,.79f*w), Offset(.27f*w,.21f*w), Offset(.79f*w,.73f*w)))
                        drawLine(softText,point,tip,w*.113f,StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(title),fontSize=17.sp,fontWeight=FontWeight.SemiBold)
        Text(description,Modifier.padding(top=2.dp),fontSize=13.sp,lineHeight=17.sp,color=softText)
    }
}

@Composable
private fun Section(label: Int, content: @Composable ColumnScope.() -> Unit) {
    Text(stringResource(label),Modifier.padding(start=9.dp,top=18.dp,bottom=8.dp).semantics { heading() },
        color=LocalPalette.current.accent,fontSize=14.sp,fontWeight=FontWeight.SemiBold)
    val shape=RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color.White.copy(.078f))
        .border(.65.dp,Color.White.copy(.12f),shape),content=content)
}

@Composable
private fun Footnote(label: Int) {
    Text(stringResource(label), Modifier.padding(start=9.dp,end=9.dp,top=9.dp),
        fontSize=12.sp,lineHeight=17.sp,color=softText)
}

@Composable
private fun DividerLine() = Spacer(Modifier.padding(start=52.dp).fillMaxWidth().height(.6.dp)
    .background(Color.White.copy(.13f)))

@Composable
private fun Setting(label: Int, selected: Boolean? = null, icon: @Composable () -> Unit = { SettingMark(label) },
                    onTap: () -> Unit) {
    val ui=LocalSession.current
    val invoke = { if (ui.panel==Panel.Settings) onTap() }
    val click = if (selected == null) Modifier.clickable(role=Role.Button,onClick=invoke)
        else Modifier.toggleable(selected,role=Role.Switch) { invoke() }
    Row(Modifier.fillMaxWidth().then(click).heightIn(min=52.dp).padding(horizontal=14.dp,vertical=9.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(26.dp),contentAlignment=Alignment.Center) { icon() }
        Text(stringResource(label),Modifier.weight(1f),fontSize=15.sp,lineHeight=20.sp,fontWeight=FontWeight.Medium)
        if (selected == null) {
            val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
            Canvas(Modifier.size(16.dp).graphicsLayer { scaleX=if (rtl) -1f else 1f }) {
                val w=size.width
                val tip=Offset(.67f*w,.5f*w)
                drawLine(softText,Offset(.36f*w,.19f*w),tip,.12f*w,StrokeCap.Round)
                drawLine(softText,Offset(.36f*w,.81f*w),tip,.12f*w,StrokeCap.Round)
            }
        } else {
            val fill by animateColorAsState(if(selected) LocalPalette.current.accent else Color.White.copy(.22f),label="switch")
            val travel by animateFloatAsState(if(selected) 1f else 0f, Design.panel,label="thumb")
            Canvas(Modifier.size(43.dp,26.dp)) {
                val pos = if (layoutDirection==LayoutDirection.Rtl) 1f-travel else travel
                val thumb = Offset(size.height/2+pos*(size.width-size.height),center.y)
                drawRoundRect(fill,cornerRadius=CornerRadius(center.y))
                drawCircle(Color.Black.copy(.15f),center.y*.87f,thumb+Offset(0f,.7.dp.toPx()))
                drawCircle(Color.White,center.y*.82f,thumb)
            }
        }
    }
}

@Composable
private fun WallpaperSwatch() {
    val thumb=LocalWall.current?.imageBitmap
    if (thumb!=null) Image(thumb,null,Modifier.fillMaxSize(.97f).clip(RoundedCornerShape(7.dp))
        .border(.65.dp,Color.White.copy(.42f),RoundedCornerShape(7.dp)),contentScale=ContentScale.Crop)
}

// Shared 24-unit line-art grid for launcher settings.
@Composable
private fun SettingMark(label: Int) {
    val ink=Color.White.copy(.92f)
    Spacer(Modifier.size(22.dp).drawWithCache {
        val line=Stroke(1.85f,cap=StrokeCap.Round,join=StrokeJoin.Round)
        val lightning=bolt(15f,20f)
        val roof=Path().apply {
            moveTo(2f,10.5f); lineTo(12f,2.5f); lineTo(22f,10.5f)
            moveTo(4.5f,9f); lineTo(4.5f,21f); lineTo(19.5f,21f); lineTo(19.5f,9f)
        }
        val tray=Path().apply {
            moveTo(4f,14.5f); lineTo(4f,18.5f); quadraticTo(4f,20.5f,6f,20.5f)
            lineTo(18f,20.5f); quadraticTo(20f,20.5f,20f,18.5f); lineTo(20f,14.5f)
        }
        onDrawBehind {
            scale(size.width/24f,pivot=Offset.Zero) {
                when (label) {
                    R.string.privacy_controls, R.string.protect_photos -> {
                        val shield = Path().apply {
                            moveTo(12f,2f); lineTo(20f,5f); lineTo(20f,11f)
                            quadraticTo(20f,17f,12f,22f); quadraticTo(4f,17f,4f,11f)
                            lineTo(4f,5f); close()
                        }
                        drawPath(shield,ink,style=line)
                        drawLine(ink,Offset(8.5f,11.5f),Offset(11f,14f),1.8f,StrokeCap.Round)
                        drawLine(ink,Offset(11f,14f),Offset(15.5f,9.5f),1.8f,StrokeCap.Round)
                    }
                    R.string.hide_before_typing -> {
                        drawCircle(ink,7.2f,Offset(10f,10f),style=line)
                        drawLine(ink,Offset(15.1f,15.1f),Offset(21f,21f),2f,StrokeCap.Round)
                    }
                    R.string.drag_only_editing -> for (i in 0..5) {
                        drawCircle(ink,1.8f,Offset(8.5f+7*(i%2),5f+7*(i/2)))
                    }
                    R.string.organize -> for(i in 0..3) drawRoundRect(ink,Offset(3f+i%2*10f,3f+i/2*10f),
                        Size(8f,8f),CornerRadius(2.5f),style=line)
                    R.string.time -> {
                        drawCircle(ink,9.5f,Offset(12f,12f),style=line)
                        drawLine(ink,Offset(12f,6.5f),Offset(12f,12f),1.9f,StrokeCap.Round)
                        drawLine(ink,Offset(12f,12f),Offset(16f,14.5f),1.9f,StrokeCap.Round)
                    }
                    R.string.charging_animation -> translate(4.5f,2f) { drawPath(lightning,ink,style=line) }
                    R.string.show_status -> for (i in 0..3) drawRoundRect(ink,Offset(2.5f+i*5.3f,16f-i*4f),
                        Size(3.3f,5f+i*4f),CornerRadius(1.5f))
                    R.string.reduce -> {
                        drawCircle(ink,7f,Offset(9f,9f),style=line)
                        drawCircle(ink,7f,Offset(15f,15f),style=line)
                    }
                    R.string.export_layout -> {
                        drawPath(tray,ink,style=line)
                        drawLine(ink,Offset(12f,15.5f),Offset(12f,3.5f),1.85f,StrokeCap.Round)
                        drawLine(ink,Offset(7.5f,8f),Offset(12f,3.5f),1.85f,StrokeCap.Round)
                        drawLine(ink,Offset(16.5f,8f),Offset(12f,3.5f),1.85f,StrokeCap.Round)
                    }
                    R.string.import_layout -> {
                        drawPath(tray,ink,style=line)
                        drawLine(ink,Offset(12f,3.5f),Offset(12f,15.5f),1.85f,StrokeCap.Round)
                        drawLine(ink,Offset(7.5f,11f),Offset(12f,15.5f),1.85f,StrokeCap.Round)
                        drawLine(ink,Offset(16.5f,11f),Offset(12f,15.5f),1.85f,StrokeCap.Round)
                    }
                    R.string.open_android -> {
                        for (i in 0..2) {
                            val y=5f+i*7f
                            val x=if(i==1) 15f else 9f
                            drawLine(ink,Offset(3f,y),Offset(x-3f,y),1.9f,StrokeCap.Round)
                            drawLine(ink,Offset(x+3f,y),Offset(21f,y),1.9f,StrokeCap.Round)
                            drawCircle(ink,2.5f,Offset(x,y),style=line)
                        }
                    }
                    else -> drawPath(roof,ink,style=line)
                }
            }
        }
    })
}

@Composable
private fun PrivacyControls(ui: Session, look: Look) {
    val model=ui.model
    fun update(change: (Look) -> Look) = model.privacy(change(ui.home.look))
    val accent=LocalPalette.current.accent
    var names by remember { mutableStateOf<Set<String>?>(null) }
    var checked by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val failure=model.migrationFailed
    LaunchedEffect(model.copyRevision) {
        names=model.copies()
        checked=true
    }
    val count=names?.size ?: 0
    val active=look.wall.startsWith("sky-")
    val shape=RoundedCornerShape(23.dp)
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(Brush.linearGradient(listOf(accent.copy(.17f),accent.copy(.04f))))
        .border(.75.dp,accent.copy(.23f),shape).padding(16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).background(accent.copy(.16f),CircleShape),
                contentAlignment=Alignment.Center) { SettingMark(R.string.privacy_controls) }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.private_photos),fontWeight=FontWeight.SemiBold,fontSize=17.sp)
                Text(when {
                    !checked || model.removingPhotos -> stringResource(R.string.checking_photos)
                    names==null || failure -> stringResource(R.string.secure_failed)
                    count==0 -> stringResource(R.string.no_private_photos)
                    else -> pluralStringResource(R.plurals.copies_count,count,count)
                },fontSize=14.sp,lineHeight=18.sp,color=accent)
            }
        }
        Text(stringResource(if (model.recovering) R.string.no_cleanup else R.string.photo_details),
            Modifier.padding(top=12.dp),fontSize=13.sp,lineHeight=18.sp,color=softText)
        if (checked && !model.recovering && (names==null || count>0 || active)) {
            Box(Modifier.fillMaxWidth().padding(top=13.dp).clip(RoundedCornerShape(15.dp))
                .background(Color.Black.copy(.17f)).clickable(enabled=!model.removingPhotos,role=Role.Button) {
                    if (ui.panel==Panel.Settings) confirm=true
                }
                .heightIn(min=48.dp).padding(horizontal=9.dp,vertical=6.dp),contentAlignment=Alignment.Center) {
                Text(stringResource(R.string.clear_private),fontWeight=FontWeight.Medium,fontSize=14.sp,
                    color=Color(0xffffc7c9))
            }
        }
    }
    Section(R.string.appearance) {
        Setting(R.string.protect_photos,look.protectPhotos) { update { it.copy(protectPhotos=!it.protectPhotos) } }
    }
    Footnote(R.string.protect_hint)
    Section(R.string.search) {
        Setting(R.string.hide_before_typing,look.hideBeforeTyping) { update { it.copy(hideBeforeTyping=!it.hideBeforeTyping) } }
    }
    Footnote(R.string.query_hint)
    Section(R.string.home_options) {
        Setting(R.string.drag_only_editing,look.dragOnlyEditing) { update { it.copy(dragOnlyEditing=!it.dragOnlyEditing) } }
    }
    Footnote(R.string.drag_only_hint)
    Footnote(R.string.access_info)
    if (confirm) AlertDialog(
        onDismissRequest={ confirm=false },
        title={ Text(stringResource(R.string.clear_confirm),fontSize=21.sp,fontWeight=FontWeight.SemiBold) },
        text={ Text(stringResource(R.string.clear_description),fontSize=15.sp) },
        confirmButton={ TextButton(onClick={
            confirm=false
            model.erasePhotos(names ?: emptySet())
        }) { Text(stringResource(R.string.delete_local),color=Color(0xffffb6bc)) } },
        dismissButton={ TextButton(onClick={ confirm=false }) { Text(stringResource(R.string.cancel),color=accent) } },
        containerColor=Color(0xff132136))
}
