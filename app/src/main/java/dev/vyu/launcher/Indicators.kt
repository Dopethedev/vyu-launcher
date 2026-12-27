package dev.vyu.launcher

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

// Only the visible glyphs, status cards and one-shot notice read this state.
internal val LocalStatus = staticCompositionLocalOf<State<DeviceStatus>> { error("Missing device status") }
internal val Mint = Color(0xff86ffcb)
private val Amber = Color(0xffffcc78)

internal fun WifiLink.label() = when (this) {
    WifiLink.Unknown -> R.string.status_unknown
    WifiLink.Inactive -> R.string.wifi_inactive
    WifiLink.Limited -> R.string.wifi_limited
    WifiLink.Connected -> R.string.wifi_connected
}

@Composable
internal fun DeviceStatus.powerLabel(): String {
    val value = percent ?: return stringResource(R.string.status_unknown)
    val mode = when {
        charging -> R.string.battery_charging
        plugged && value == 100 -> R.string.battery_full
        plugged -> R.string.battery_plugged
        else -> R.string.battery_discharge
    }
    return stringResource(R.string.battery_summary, stringResource(R.string.amount, value), stringResource(mode))
}

internal fun DeviceStatus.batteryColor(normal: Color): Color = when {
    charging -> Mint
    percent != null && percent <= 15 -> Amber
    else -> normal
}

@Composable
internal fun HomeStatus(modifier: Modifier) {
    val ui = LocalSession.current
    val state by LocalStatus.current
    val name = stringResource(R.string.settings)
    val summary = stringResource(R.string.status_summary, stringResource(state.wifi.label()), state.powerLabel())
    Row(modifier.semantics {
        contentDescription = name
        stateDescription = summary
    }.clickable(role = Role.Button) { ui.panel = Panel.Settings },
        verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(1.dp).height(15.dp).background(Color.White.copy(.29f)))
        Spacer(Modifier.width(10.dp))
        WifiMark(state.wifi, Color.White, 18.dp)
        Spacer(Modifier.width(6.dp))
        BatteryMark(state, Color.White, 31.dp)
    }
}

// The fan indicates a Wi-Fi link, never an invented number of signal bars.
@Composable
internal fun WifiMark(link: WifiLink, normal: Color, width: Dp) {
    val color = when(link) {
        WifiLink.Limited -> Amber
        WifiLink.Inactive, WifiLink.Unknown -> normal.copy(.66f)
        else -> normal
    }
    Canvas(Modifier.size(width)) {
        val w = size.width
        val pivot = Offset(w * .5f, w * .795f)
        val stroke = Stroke(w * .112f, cap = StrokeCap.Round)
        for (i in 1..3) {
            val r = w * (.055f + .185f * i)
            drawArc(color, 226f, 88f, false, topLeft = pivot - Offset(r,r),
                size = Size(2*r,2*r), style = stroke)
        }
        drawCircle(color, w * .079f, pivot)
        if (link == WifiLink.Inactive || link == WifiLink.Unknown) {
            val a = Offset(w * .16f,w * .13f)
            val b = Offset(w * .85f,w * .85f)
            drawLine(Color(0xff1c2736),a,b,w * .19f, StrokeCap.Round)
            drawLine(color,a,b,w * .10f,StrokeCap.Round)
        }
        if (link == WifiLink.Limited) {
            drawLine(color,Offset(.88f*w,.57f*w),Offset(.88f*w,.74f*w),.092f*w,StrokeCap.Round)
            drawCircle(color,.05f*w,Offset(.88f*w,.89f*w))
        }
    }
}

internal fun bolt(width: Float, height: Float) = Path().apply {
    moveTo(.60f * width, 0f)
    lineTo(.035f * width, .565f * height)
    lineTo(.415f * width, .565f * height)
    lineTo(.285f * width, height)
    lineTo(.965f * width, .38f * height)
    lineTo(.57f * width, .38f * height)
    close()
}

// Draw the digits as part of the small battery glyph. The same value is also
// exposed as accessible text, with a full-size scalable label inside Settings.
@Composable
internal fun BatteryMark(status: DeviceStatus, normal: Color, width: Dp) {
    val color = status.batteryColor(normal)
    val numeral = status.percent?.let { String.format(java.util.Locale.getDefault(), "%d", it) } ?: "–"
    Spacer(Modifier.size(width, width*.53f).drawWithCache {
        val h = size.height
        val body = size.width * .902f
        val ink = Color(0xff0b1824)
        val symbol = bolt(.39f*h,.64f*h)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = h * (if (status.charging && numeral.length == 3) .61f else .71f)
            this.color = ink.toArgb()
        }
        val x = body * if (status.charging) .39f else .50f
        val baseline = (h - paint.ascent() - paint.descent()) * .5f
        onDrawBehind {
            drawRoundRect(color, size=Size(body,h), cornerRadius=CornerRadius(h*.3f))
            drawRoundRect(color.copy(.78f), Offset(size.width*.942f,h*.32f),
                Size(.058f*size.width,h*.36f),CornerRadius(h*.055f))
            drawIntoCanvas { it.nativeCanvas.drawText(numeral,x,baseline,paint) }
            if (status.charging) translate(body*.726f,h*.18f) { drawPath(symbol,ink) }
        }
    })
}

@Composable
internal fun BoxScope.ChargingNotice(ui: Session, tray: Dp, width: Dp, room: () -> Dp) {
    val state by LocalStatus.current
    val event = state.chargeEvent
    if (event == 0L) return
    // Consume each transition once. Never defer a stale animation to a later
    // Home visit or replay it when switching the preference back on.
    val enabled = LocalControls.current.chargeAnimation
    val window = LocalWindowInfo.current
    val visible by remember(ui, window) { derivedStateOf {
        window.isWindowFocused && !ui.editing && ui.panel == Panel.None &&
            ui.retainedPanel == null && ui.folder == null && !ui.folderClosing &&
            !ui.pulling && ui.progress == 0f && ui.drag == null &&
            !ui.pager.isScrollInProgress && ui.pager.currentPage < ui.pages
    } }
    var active by remember(event) { mutableStateOf(visible && enabled) }
    if (!active) return
    if (!visible || !enabled || !state.plugged) {
        SideEffect { active = false }
        return
    }
    val percent = state.percent
    val charge = stringResource(R.string.battery_charging)
    val label = state.powerLabel()
    // On full pages put a small charging ring beside Search so the notice
    // cannot cover a shortcut. All positions remain fixed and tappable.
    val compact = room() < 80.dp || width < 300.dp || LocalDensity.current.fontScale > 1.34f
    val edge = if (LocalControls.current.showStatus) 103.dp else 63.dp
    val diameter = minOf(40.dp, width/2 - edge - 2.dp)
    if (compact && diameter < 20.dp) {
        SideEffect { active=false }
        return
    }
    // Removing the notice also cancels its spring, sweep and timeout.
    val appear = remember(event) { Animatable(0f) }
    val sweep = remember(event) { Animatable(0f) }
    LaunchedEffect(event) {
        appear.animateTo(1f, Design.panel)
        sweep.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        delay(1200)
        appear.animateTo(0f,tween(180))
        active = false
    }
    val position = if (compact) Modifier.padding(bottom=tray+38.dp-diameter/2)
        .offset(x=edge+diameter/2) else Modifier.padding(bottom=tray+72.dp)
    Glass(Modifier.align(Alignment.BottomCenter).then(position)
        .widthIn(max=340.dp).graphicsLayer {
            val p = appear.value
            alpha = p.coerceIn(0f,1f)
            translationY = (if (compact) 4.dp else 12.dp).toPx()*(1-p)
            scaleX = .86f+.14f*p
            scaleY = scaleX
        }.clearAndSetSemantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = label
        }, 36.dp, dense = true, interactive = false) {
        Row(Modifier.background(Brush.horizontalGradient(listOf(Mint.copy(.13f),Color.Transparent)))
            .padding(if (compact) PaddingValues(4.dp) else PaddingValues(start=10.dp,end=21.dp,top=9.dp,bottom=9.dp)),
            verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(11.dp)) {
            Spacer(Modifier.size(if (compact) diameter-8.dp else 42.dp).drawWithCache {
                val d = size.width
                val stroke = Stroke(width = d * .078f, cap = StrokeCap.Round)
                val ring = Brush.sweepGradient(listOf(Mint,Color(0xff6ee8ff),Mint))
                val symbol = bolt(.35f*d,.51f*d)
                val start = Offset(.05f*d,.05f*d)
                val area = Size(.90f*d,.90f*d)
                onDrawBehind {
                    drawCircle(Mint.copy(.22f), .45f*d, style = stroke)
                    if (percent != null) drawArc(ring,-90f,3.6f*percent*sweep.value,false,start,area,style=stroke)
                    translate(.325f*d,.245f*d) { drawPath(symbol,Mint) }
                }
            })
            if (!compact) {
                Text(charge,fontSize=16.sp,fontWeight=FontWeight.Medium)
                if (percent != null) Text(stringResource(R.string.amount,percent),fontSize=19.sp,
                    fontWeight=FontWeight.Bold,color=Mint)
            }
        }
    }
}
