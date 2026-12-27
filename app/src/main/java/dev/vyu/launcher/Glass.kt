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
// Avoid invalidating every cell when only the palette or glass slider changes.
internal data class Controls(val large:Boolean,val showStatus:Boolean,val chargeAnimation:Boolean,val hideBeforeTyping:Boolean)
internal val LocalControls=compositionLocalOf { Controls(false,true,true,false) }
internal val LocalReducedGlass=compositionLocalOf { false }
val LocalApps=staticCompositionLocalOf<Apps> { error("No catalog") }
val LocalInventory=compositionLocalOf<Map<String,App>> { emptyMap() }

// The shader is created once per prepared wallpaper, on the wallpaper worker.
// Coordinates passed to it are relative to this surface, including during a folder zoom.
@RequiresApi(33)
class Lens(bitmap: Bitmap,detail:Bitmap,w:Int,h:Int,shaded:Boolean) {
    private val shader=RuntimeShader("""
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
            float2 normal=sign(p)*n/max(len,0.001);
            float band=min(radius*0.74, min(halfSize.x,halfSize.y)*0.45);
            band=clamp(band,1.0,46.0);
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
    """.trimIndent())
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    init {
        fun input(name:String,b:Bitmap) {
            shader.setInputShader(name,BitmapShader(b,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply {
                setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
            })
        }
        input("backdrop",bitmap)
        input("detail",detail)
        shader.setFloatUniform("shadeScale",if(shaded) 1f/h else 0f)
        shader.setFloatUniform("factor",bitmap.width.toFloat()/w,bitmap.height.toFloat()/h)
        shader.setFloatUniform("sharpFactor",detail.width.toFloat()/w,detail.height.toFloat()/h)
    }
    fun draw(scope:DrawScope,origin:Offset,zoom:Float,r:Float,touch:Offset,strength:Float,clarity:Float) = with(scope) {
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
}

// A moving page carries its glass with it. Sample in page coordinates
// so a horizontal slide can reuse the rendered layer. Keep vertical scrolling live.
class GlassPlane(val inset:Offset) { var root:LayoutCoordinates?=null }
val LocalPlane=staticCompositionLocalOf<GlassPlane?> { null }

val LocalViewport=staticCompositionLocalOf { IntSize.Zero }
@Composable
fun Glass(
    modifier:Modifier = Modifier, radius:Dp=Design.corner, dense:Boolean=false,
    transform:(()->Rect)?=null, radiusScale:(()->Float)?=null, interactive:Boolean=true, sheetAnchor:(()->Offset)?=null,
    clipShape:Shape?=null, content:@Composable BoxScope.()->Unit
) {
    val cacheSurface=sheetAnchor!=null
    val plane=LocalPlane.current
    val ui=LocalSession.current
    val wall=LocalWall.current
    val viewport=LocalViewport.current
    val reduced=LocalReducedGlass.current
    val palette=LocalPalette.current
    val opacity=LocalGlassOpacity.current
    val outline=remember(radius) { RoundedCornerShape(radius) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var touch by remember { mutableStateOf(Offset.Zero) }
    var pressed by remember { mutableStateOf(false) }
    val strength=animateFloatAsState(if(pressed) 1f else 0f, spring(.84f,410f),label="highlight")
    val soft=remember(wall){ wall?.soft?.asImageBitmap() }
    var failed by remember(wall) { mutableStateOf(false) }
    val placed=if(cacheSurface || transform!=null) modifier else modifier.onGloballyPositioned {
        if(plane==null || ui.cuePage<0 || origin==Offset.Zero) {
            val parent=plane?.root
            origin=if(plane!=null && parent!=null && parent.isAttached)
                parent.localPositionOf(it,Offset.Zero)+plane.inset else it.localToRoot(Offset.Zero)
        }
    }
    val surface=placed
        .graphicsLayer {
            shadowElevation=Design.shadow.toPx()
            clip=true
            shape=if(radiusScale==null) clipShape ?: outline else RoundedCornerShape(radius*radiusScale())
        }
        // The node also shields empty areas of the sheet from outside taps.
        .then(if (!interactive) Modifier else Modifier.pointerInput(reduced,plane,cacheSurface) {
            if (!reduced && !cacheSurface) awaitEachGesture {
                val down=awaitFirstDown(false,PointerEventPass.Initial)
                // Don't dirty the entire cached page to follow a swipe across
                // one glass tile. Only the decorative glint waits for touch slop.
                // Input continues immediately to the pager and click handlers.
                if(plane!=null) {
                    val moved=withTimeoutOrNull(85L) {
                        do {
                            val e=awaitPointerEvent(PointerEventPass.Initial)
                            val p=e.changes.first()
                            if(p.id!=down.id || !p.pressed ||
                                (p.position-down.position).getDistance()>viewConfiguration.touchSlop) break
                        } while(true)
                        true
                    }
                    if(moved==true) return@awaitEachGesture
                }
                touch=down.position
                pressed=true
                try {
                    do {
                        val e=awaitPointerEvent(PointerEventPass.Initial)
                        val point=e.changes.first().position
                        if(plane!=null && (point-down.position).getDistance()>viewConfiguration.touchSlop) break
                        touch=point
                    } while(e.changes.any { it.pressed })
                } finally { pressed=false }
            }
        })
    val backing=Modifier.drawWithCache {
        val baseRadius=min(radius.toPx(),size.minDimension/2)
        val rim=Brush.linearGradient(0f to Color.White.copy(.93f),.27f to Color.White.copy(.45f),
            .57f to Color.White.copy(.12f),.87f to Color.White.copy(.48f),1f to Color.White.copy(.72f))
        val tint=Brush.verticalGradient(0f to Color.White.copy(.22f),.18f to Color.White.copy(.085f),
            .65f to Color.White.copy(.035f),1f to palette.accent.copy(.155f))
        val stroke=Stroke(Design.rim.dp.toPx()*2)
        val shade=when {
            reduced -> .92f
            palette==Preset.Koi && dense -> .84f+.10f*opacity
            dense -> .56f+.35f*opacity
            palette==Preset.Koi -> .67f+.21f*opacity
            wall?.bright==true -> .27f+.48f*opacity
            else -> .025f+.56f*opacity
        }
        onDrawBehind {
            val lens=wall?.lens
            val r=baseRadius*(radiusScale?.invoke() ?: 1f)
            val bounds=transform?.invoke()
            val zoom=if(bounds==null || size.width<=0f) 1f else (bounds.width/size.width).coerceAtLeast(.01f)
            // The lens travels with the sheet. Sample its final resting region
            // once, independent of the animated translation.
            val start=if(sheetAnchor!=null) sheetAnchor()-Offset(size.width/2,size.height+10.dp.toPx())
                else bounds?.topLeft ?: origin
            val shaderOk=if(!failed && !reduced && Build.VERSION.SDK_INT>=33 && lens!=null) {
                try {
                    lens.draw(this,start,zoom,r,touch,strength.value,if(dense)0f else 1f-opacity)
                    true
                } catch (_:RuntimeException) { failed=true; false }
            } else false
            if (!shaderOk && soft!=null) {
                drawImage(soft,dstOffset=(-start/zoom).round(),dstSize=IntSize(
                    (viewport.width/zoom).toInt(),(viewport.height/zoom).toInt()))
            }
            drawRect(palette.shade.copy(shade))
            drawRect(tint,alpha=if(dense || reduced) .46f else .75f+opacity*.25f)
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
