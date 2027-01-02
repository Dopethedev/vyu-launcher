package dev.vyu.launcher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.*
import kotlin.math.min

object Design {
    val gutter=16.dp
    val icon=60.dp
    val large=68.dp
    val tray=90.dp
    val corner=32.dp
    val caption=12.sp
    val body=16.sp
    val title=32.sp
    const val fade=200
    const val press=78
    const val hover=520L
    const val rim=.65f
    val shadow=8.dp
    val settle=spring<Float>(.87f,438f)
    val expand=spring<Float>(.88f,334f)
    val search=spring<Float>(.93f,550f,visibilityThreshold=.003f)
    val release=spring<Float>(.69f,530f)
    val page=spring<Float>(.94f,630f,visibilityThreshold=.8f)
    val panel=spring<Float>(.89f,466f)
}
val LocalGlassOpacity=compositionLocalOf { Look().opacity/100f }
val LocalWall=compositionLocalOf<Wallpaper?> { null }
internal val LocalWallState=staticCompositionLocalOf<State<Wallpaper?>> { mutableStateOf(null) }
internal val LocalGlassOpacityState=staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(Look().opacity/100f) }
// Avoid invalidating every cell when only the palette or glass slider changes.
internal data class Controls(val large:Boolean,val showStatus:Boolean,val chargeAnimation:Boolean,val hideBeforeTyping:Boolean)
internal val LocalControls=compositionLocalOf { Controls(false,true,true,false) }
internal val LocalReducedGlass=compositionLocalOf { false }
internal val LocalReducedGlassState=staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }
val LocalApps=staticCompositionLocalOf<Apps> { error("No catalog") }
val LocalInventory=compositionLocalOf<Map<String,App>> { emptyMap() }

private const val LENS_SHADER = """
uniform shader backdrop;
uniform shader detail;
uniform float2 factor;
uniform float2 sharpFactor;
uniform float2 origin;
uniform float zoom;
uniform float2 halfSize;
uniform float radius;
uniform float2 touch;
uniform float strength;
uniform float clarity;
uniform float shadeScale;
half4 main(float2 xy) {
    float2 p=xy-halfSize;
    float2 q=abs(p)-halfSize+radius;
    float2 world=origin+xy*zoom;
    // The flat interior of a dense sheet has no refraction, sharp
    // sample or edge lighting. Skip the rim math outside touch feedback.
    if (clarity<=0.01 && strength==0.0 && max(q.x,q.y)<=0.0 && radius>=1.0) {
        return half4(backdrop.eval(world*factor).rgb,1.0);
    }
    float2 n=max(q,float2(0.0));
    float len=length(n);
    float depth=radius-len-min(max(q.x,q.y),0.0);
    float band=min(radius*0.74, min(halfSize.x,halfSize.y)*0.45);
    band=clamp(band,1.0,46.0);
    if (clarity<=0.01 && strength==0.0 && depth>=band) {
        return half4(backdrop.eval(world*factor).rgb,1.0);
    }
    float2 normal=sign(p)*n/max(len,0.001);
    float edge=1.0-smoothstep(0.0,band,depth);
    float2 warped=world-normal*(edge*edge*band*zoom*1.25);
    half3 col=backdrop.eval(warped*factor).rgb;
    if (clarity>0.01) {
        half3 fine=detail.eval(warped*sharpFactor).rgb;
        // Undo the baked shade only where glass uses sharp detail.
        // Avoid retaining a second full-size photo for this sample.
        if (shadeScale>0.0) {
            float y=clamp(warped.y*shadeScale,0.0,1.0);
            float transmission=125.0 + 92.0*y - 122.0*max(y-0.5,0.0);
            fine=clamp(fine*(255.0/transmission),0.0,1.0);
        }
        col=mix(col,fine,clarity*(0.24+edge*0.59));
    }
    float key=dot(normal,float2(-0.55,-0.835));
    float light=max(key,0.0)+0.64*max(-key,0.0);
    float gleam=light*light;
    float bounce=1.0-smoothstep(0.0,0.36,abs(edge-0.66));
    float finger=strength*(1.0-smoothstep(0.0,min(halfSize.y*2.5,330.0),length(xy-touch)));
    col*=1.0-0.13*bounce;
    col+=half3(0.90,0.965,1.0)*(edge*edge*(0.042+0.23*gleam)+finger*(0.055+edge*0.27));
    return half4(col,1.0);
}
"""

// The shader is created once per prepared wallpaper, on the wallpaper worker.
// Coordinates passed to it are relative to this surface, including during a folder zoom.
@RequiresApi(33)
class Lens(bitmap: Bitmap,detail:Bitmap,w:Int,h:Int,shaded:Boolean) {
    private val backdrop=BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply {
        setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
    }
    private val detailShader=BitmapShader(detail,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply {
        setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
    }
    private val shadeScale:Float
    private val factorX:Float
    private val factorY:Float
    private val sharpFactorX:Float
    private val sharpFactorY:Float
    private val shader=RuntimeShader(LENS_SHADER)
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    init {
        require(w>0 && h>0)
        shadeScale=if(shaded) 1f/h else 0f
        factorX=bitmap.width.toFloat()/w
        factorY=bitmap.height.toFloat()/h
        sharpFactorX=detail.width.toFloat()/w
        sharpFactorY=detail.height.toFloat()/h
        shader.setInputShader("backdrop",backdrop)
        shader.setInputShader("detail",detailShader)
        shader.setFloatUniform("shadeScale",shadeScale)
        shader.setFloatUniform("factor",factorX,factorY)
        shader.setFloatUniform("sharpFactor",sharpFactorX,sharpFactorY)
    }
    fun draw(scope:DrawScope,origin:Offset,zoom:Float,r:Float,touch:Offset,strength:Float,clarity:Float) = with(scope) {
        if(size.width<=0f || size.height<=0f) return
        shader.setFloatUniform("origin",origin.x,origin.y)
        shader.setFloatUniform("zoom",zoom)
        shader.setFloatUniform("halfSize",size.width/2,size.height/2)
        shader.setFloatUniform("radius",r)
        shader.setFloatUniform("touch",touch.x,touch.y)
        shader.setFloatUniform("strength",strength)
        shader.setFloatUniform("clarity",clarity)
        paint.shader=shader
        // The parent clips the whole surface, including the tint and rim.
        // Use one rectangular shader draw for every shape, from a circular
        // Koi folder to the sheet. Radius still drives the optical profile.
        drawIntoCanvas { it.nativeCanvas.drawRect(0f,0f,size.width,size.height,paint) }
    }
    internal fun warmUp(canvas:android.graphics.Canvas,w:Float,h:Float) {
        if(w<=0f || h<=0f) return
        val warm=RuntimeShader(LENS_SHADER)
        warm.setInputShader("backdrop",backdrop)
        warm.setInputShader("detail",detailShader)
        warm.setFloatUniform("shadeScale",shadeScale)
        warm.setFloatUniform("factor",factorX,factorY)
        warm.setFloatUniform("sharpFactor",sharpFactorX,sharpFactorY)
        warm.setFloatUniform("origin",0f,0f)
        warm.setFloatUniform("zoom",1f)
        warm.setFloatUniform("halfSize",w/2f,h/2f)
        warm.setFloatUniform("radius",min(w,h)*.25f)
        warm.setFloatUniform("touch",w/2f,h/2f)
        val warmPaint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { shader=warm }
        warm.setFloatUniform("strength",0f)
        warm.setFloatUniform("clarity",0f)
        canvas.drawRect(0f,0f,w,h,warmPaint)
        warm.setFloatUniform("strength",.5f)
        warm.setFloatUniform("clarity",.7f)
        canvas.drawRect(0f,0f,w,h,warmPaint)
    }
}

// A moving page carries its glass with it. Sample in page coordinates
// so a horizontal slide can reuse the rendered layer. Keep vertical scrolling live.
class GlassPlane(val inset:Offset) {
    var root:LayoutCoordinates?=null
    var frozen:Boolean=false
}
val LocalPlane=staticCompositionLocalOf<GlassPlane?> { null }

// Suspend on Final pass so Compose hit-testing stops at modal sheets without
// stealing child clicks/scrolls or adding spurious Accessibility nodes.
internal fun Modifier.shieldTaps(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Final)
    }
}

private fun blendOver(fg: Color, fgAlpha: Float, bg: Color, bgAlpha: Float): Color {
    val fa = (fg.alpha * fgAlpha).coerceIn(0f, 1f)
    val ba = (bg.alpha * bgAlpha).coerceIn(0f, 1f)
    val outA = fa + ba * (1f - fa)
    if (outA <= 0f) return Color.Transparent
    val inv = 1f / outA
    val keep = ba * (1f - fa)
    return Color(
        red = (fg.red * fa + bg.red * keep) * inv,
        green = (fg.green * fa + bg.green * keep) * inv,
        blue = (fg.blue * fa + bg.blue * keep) * inv,
        alpha = outA
    )
}

val LocalViewport=staticCompositionLocalOf { IntSize.Zero }
@Composable
fun Glass(
    modifier:Modifier = Modifier, radius:Dp=Design.corner, dense:Boolean=false,
    transform:(()->Rect)?=null, radiusScale:(()->Float)?=null, interactive:Boolean=true, sheetAnchor:(()->Offset)?=null,
    clipShape:Shape?=null, shadow:Boolean=true, lightweight:Boolean=false,
    cacheBacking:Boolean=sheetAnchor!=null, content:@Composable BoxScope.()->Unit
) {
    val cacheSurface=cacheBacking
    val hasSheetAnchor=sheetAnchor!=null
    val plane=LocalPlane.current
    val wallState=LocalWallState.current
    val viewport=LocalViewport.current
    val reducedState=LocalReducedGlassState.current
    val paletteState=LocalPaletteState.current
    val opacityState=LocalGlassOpacityState.current
    val outline=remember(radius) { RoundedCornerShape(radius) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val highlightEnabled=interactive && !cacheSurface && !lightweight
    val touch=if(highlightEnabled) remember { mutableStateOf(Offset.Zero) } else null
    val pressed=if(highlightEnabled) remember { mutableStateOf(false) } else null
    val strength=if(pressed!=null) animateFloatAsState(if(pressed.value) 1f else 0f, spring(.84f,410f),label="highlight") else null
    val shaderFailed=remember { arrayOfNulls<Lens>(1) }
    val placed=when {
        hasSheetAnchor || transform!=null -> modifier
        plane!=null -> modifier.onPlaced {
            if(!plane.frozen || origin==Offset.Zero) {
                val parent=plane.root
                origin=if(parent!=null && parent.isAttached)
                    parent.localPositionOf(it,Offset.Zero)+plane.inset else it.localToRoot(Offset.Zero)
            }
        }
        else -> modifier.onGloballyPositioned {
            val next=if(cacheSurface && viewport.width>0 && viewport.height>0) {
                Offset((viewport.width-it.size.width)*.5f,(viewport.height-it.size.height)*.5f)
            } else it.localToRoot(Offset.Zero)
            if((next-origin).getDistanceSquared()>1f) origin=next
        }
    }
    val surface=placed
        .graphicsLayer {
            shadowElevation=if(shadow) Design.shadow.toPx() else 0f
            clip=true
            shape=clipShape ?: outline
        }
        // The node also shields empty areas of the sheet from outside taps.
        .then(if (!interactive) Modifier else Modifier.pointerInput(touch,pressed) {
            if (touch!=null && pressed!=null) awaitEachGesture {
                val down=awaitFirstDown(false,PointerEventPass.Initial)
                if(reducedState.value) return@awaitEachGesture
                // Wait past touch slop so dragging or scrolling over a glass
                // tile or sheet never latches the decorative touch glint.
                // Input continues immediately to the pager, scroll and click handlers.
                val moved=withTimeoutOrNull(85L) {
                    do {
                        val e=awaitPointerEvent(PointerEventPass.Initial)
                        val p=e.changes.firstOrNull { it.id==down.id } ?: break
                        if(!p.pressed ||
                            (p.position-down.position).getDistance()>viewConfiguration.touchSlop) break
                    } while(true)
                    true
                }
                if(moved==true || reducedState.value) return@awaitEachGesture
                touch.value=down.position
                pressed.value=true
                try {
                    do {
                        val e=awaitPointerEvent(PointerEventPass.Initial)
                        val p=e.changes.firstOrNull { it.id==down.id } ?: break
                        val point=p.position
                        if((point-down.position).getDistance()>viewConfiguration.touchSlop) break
                        touch.value=point
                    } while(p.pressed && !reducedState.value)
                } finally { pressed.value=false }
            }
        })
    val backing=Modifier.drawWithCache {
        val maxR=(kotlin.math.floor(size.minDimension)*.5f - 1f/16f).coerceAtLeast(0f)
        val baseRadius=min(radius.toPx(),maxR)
        val rim=Brush.linearGradient(0f to Color.White.copy(.93f),.27f to Color.White.copy(.45f),
            .57f to Color.White.copy(.12f),.87f to Color.White.copy(.48f),1f to Color.White.copy(.72f))
        val stroke=Stroke(Design.rim.dp.toPx()*2)
        var lastAccent=Color.Unspecified
        var lastShadeColor=Color.Unspecified
        var lastShadeAlpha=-1f
        var lastTintAlpha=-1f
        var cachedOverlay:Brush?=null
        onDrawBehind {
            val wall=wallState.value
            val palette=paletteState.value
            val opacity=opacityState.value
            val reduced=reducedState.value
            val shade=when {
                reduced -> .92f
                palette==Preset.Koi && dense -> .84f+.10f*opacity
                dense -> .56f+.35f*opacity
                palette==Preset.Koi -> .67f+.21f*opacity
                wall?.bright==true -> .27f+.48f*opacity
                else -> .025f+.56f*opacity
            }
            val tintAlpha=if(dense || reduced) .46f else .75f+opacity*.25f
            val overlay=if(palette.accent==lastAccent && palette.shade==lastShadeColor &&
                shade==lastShadeAlpha && tintAlpha==lastTintAlpha && cachedOverlay!=null) {
                cachedOverlay!!
            } else {
                lastAccent=palette.accent
                lastShadeColor=palette.shade
                lastShadeAlpha=shade
                lastTintAlpha=tintAlpha
                Brush.verticalGradient(
                    0f to blendOver(Color.White.copy(.22f),tintAlpha,palette.shade,shade),
                    .18f to blendOver(Color.White.copy(.085f),tintAlpha,palette.shade,shade),
                    .65f to blendOver(Color.White.copy(.035f),tintAlpha,palette.shade,shade),
                    1f to blendOver(palette.accent.copy(.155f),tintAlpha,palette.shade,shade)
                ).also { cachedOverlay=it }
            }
            val lens=wall?.lens
            val r=if(radiusScale==null) baseRadius else min(baseRadius*radiusScale(),maxR)
            val bounds=transform?.invoke()
            val zoom=if(bounds==null || size.width<=0f) 1f else (bounds.width/size.width).coerceAtLeast(.05f)
            // The lens travels with the sheet. Sample its final resting region
            // once, independent of the animated translation.
            val start=if(sheetAnchor!=null) sheetAnchor()-Offset(size.width/2,size.height+10.dp.toPx())
                else bounds?.topLeft ?: origin
            val shaderOk=if(!lightweight && !reduced && Build.VERSION.SDK_INT>=33 && lens!=null && shaderFailed[0]!==lens) {
                try {
                    lens.draw(this,start,zoom,r,touch?.value ?: Offset.Zero,strength?.value ?: 0f,if(dense)0f else 1f-opacity)
                    true
                } catch (_:RuntimeException) { shaderFailed[0]=lens; false }
            } else false
            if (!shaderOk && wall!=null && viewport.width>0 && viewport.height>0) {
                drawImage(wall.softBitmap,dstOffset=(-start/zoom).round(),dstSize=IntSize(
                    (viewport.width/zoom).toInt(),(viewport.height/zoom).toInt()))
            }
            drawRect(overlay)
            drawRoundRect(rim,cornerRadius=CornerRadius(r),style=stroke,alpha=if(reduced).42f else 1f)
        }
    }
    if(cacheSurface) {
        // Keep the lens and tint in a separate texture. Scrolling the controls
        // only translates their content and never relights the entire panel.
        Box(surface) {
            Spacer(Modifier.matchParentSize().graphicsLayer {
                compositingStrategy=CompositingStrategy.Offscreen
            }.then(backing))
            content()
        }
    } else Box(surface.then(backing),content=content)
}
