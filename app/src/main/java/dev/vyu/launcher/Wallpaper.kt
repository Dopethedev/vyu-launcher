package dev.vyu.launcher

import android.content.Context
import android.graphics.*
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withClip
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.*

class Wallpaper(
    val image: Bitmap,
    val soft: Bitmap,
    val dim: Bitmap,
    val bright: Boolean,
    val lens: Lens?,
    val isPhoto: Boolean,
    val key: String,
    val viewport: IntSize = IntSize(image.width, image.height)
) {
    val imageBitmap: ImageBitmap by lazy(LazyThreadSafetyMode.NONE) { image.asImageBitmap() }
    val softBitmap: ImageBitmap by lazy(LazyThreadSafetyMode.NONE) { soft.asImageBitmap() }
    val dimBitmap: ImageBitmap by lazy(LazyThreadSafetyMode.NONE) { dim.asImageBitmap() }
}

// Serialize the large allocations on a background-priority worker so WebP
// decoding and blur passes do not compete with UI/RenderThread frames.
private val renderWorker = Executors.newSingleThreadExecutor { r ->
    Thread({
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
        r.run()
    }, "vyu-render").apply { isDaemon = true }
}.asCoroutineDispatcher()

// Retain the focal point when a tall illustration becomes a shorter gallery
// card or landscape viewport. Private photos keep their usual centered crop.
private fun Canvas.cover(image: Bitmap, focusY: Float = .5f) {
    val scale = max(width.toFloat() / image.width, height.toFloat() / image.height)
    val x = (width - image.width * scale) / 2f
    val h = image.height * scale
    val y = (height * .5f - h * focusY).coerceIn(min(0f, height - h), 0f)
    drawBitmap(image, null, RectF(x, y, width - x, y + h), Paint(Paint.FILTER_BITMAP_FLAG))
}

// The renderer shades the display image in place. Only a private mutable
// decode of the intended size and format may skip the full-size copy.
internal fun Bitmap.matchesViewport(w: Int, h: Int) =
    width == w && height == h && isMutable && config == Bitmap.Config.ARGB_8888 && !hasAlpha()

// Decode the Studio prints straight into their final, mutable image on a
// matching screen. At 1080 × 2400 this avoids a second 9.89 MiB allocation
// and a full-screen copy. Other sizes retain the same focal crop.
private suspend fun builtIn(context: Context, w: Int, h: Int, preset: Preset): Bitmap {
    if (preset.art != 0) {
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inSampleSize = when {
                w <= 216 && h <= 400 -> 4
                w <= 400 && h <= 900 -> 2
                else -> 1
            }
        }
        val image = BitmapFactory.decodeResource(context.resources, preset.art, options)
        if (image != null) {
            if (image.matchesViewport(w,h)) return image
            try {
                currentCoroutineContext().ensureActive()
                val scaled = createBitmap(w, h)
                try {
                    Canvas(scaled).cover(image, preset.focusY)
                } catch (t: Throwable) {
                    scaled.recycle()
                    throw t
                }
                return scaled
            } finally { image.recycle() }
        }
    }
    val generated = createBitmap(w, h)
    try {
        val canvas = Canvas(generated)
        when (preset) {
            Preset.Volt -> volt(canvas)
            Preset.Orbit -> orbit(canvas)
            else -> tide(canvas, preset == Preset.Dawn)
        }
        return generated
    } catch (t: Throwable) {
        generated.recycle()
        throw t
    }
}

// Keep up to two visited collections. A visible card is also held by its
// composition, so never recycle pixels on eviction or memory pressure.
private const val GROUP_SIZE = 4
private val cards = LruCache<Preset,Bitmap>(GROUP_SIZE * 2)
internal fun trimThumbnails(clear: Boolean) {
    if (clear) cards.evictAll() else cards.trimToSize(GROUP_SIZE)
}
// Each 216 x 324 card costs 273 KiB before upload. On leaving Edit keep
// the first collection for the next open and drop unrelated cached art.
internal fun retainCollection(group: ThemeGroup) {
    for (key in cards.snapshot().keys) if (key.group != group) cards.remove(key)
}
internal fun cachedThumbnail(preset: Preset): Bitmap? = cards.get(preset)

internal suspend fun thumbnail(context: Context, preset: Preset): Bitmap = withContext(renderWorker) {
    cachedThumbnail(preset)?.let { return@withContext it }
    val bmp = builtIn(context, 216, 324, preset)
    try {
        ensureActive()
        bmp.setHasAlpha(false)
        bmp.prepareToDraw()
    } catch (t: Throwable) {
        bmp.recycle()
        throw t
    }
    cards.put(preset, bmp)
    if (context.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice)
        trimThumbnails(clear = false)
    bmp
}

internal suspend fun thumbnails(context: Context, presets: List<Preset> = Preset.entries) =
    presets.associateWith { thumbnail(context, it) }

suspend fun prepare(context: Context,key: String,width: Int,height: Int): Wallpaper = withContext(renderWorker) {
    ensureActive()
    val factor = min(1f,2400f/max(width,height))
    val w = max(1,(width*factor).roundToInt())
    val h = max(1,(height*factor).roundToInt())
    val job = currentCoroutineContext()
    val photo = if (PhotoVault.accepts(key)) {
        // Only the background renderer opens a saved photo. A legacy JPEG is
        // copied, authenticated and verified before the old copy is removed.
        val vault = PhotoVault(context)
        val data = if (vault.migrate(key)) {
            job.ensureActive()
            vault.read(key)
        } else null
        if (data==null) null else try {
            job.ensureActive()
            BitmapFactory.decodeByteArray(data,0,data.size,BitmapFactory.Options().apply {
                inMutable = true
                inPreferredConfig = Bitmap.Config.ARGB_8888
            })
        } finally {
            data.fill(0)
        }
    } else null
    val full = if (photo == null) builtIn(context,w,h,Preset.forWall(key))
    else if (photo.matchesViewport(w,h)) photo else {
        try {
            job.ensureActive()
            val scaled = createBitmap(w, h)
            try {
                Canvas(scaled).cover(photo)
            } catch (t: Throwable) {
                scaled.recycle()
                throw t
            }
            scaled
        } finally { photo.recycle() }
    }
    try {
        job.ensureActive()
        render(key,width,height,full,photo!=null)
    } catch (t: Throwable) {
        // The unpublished bitmap is safe to release even on rapid theme taps.
        full.recycle()
        throw t
    }
}

private suspend fun render(key: String,width: Int,height: Int,full: Bitmap,isPhoto:Boolean): Wallpaper {
    val job = currentCoroutineContext()
    val w = full.width
    val h = full.height
    val sw=max(1,w/8)
    val sh=max(1,h/8)
    val soft=createBitmap(sw,sh)
    var dim: Bitmap? = null
    var detail: Bitmap? = null
    try {
        Canvas(soft).drawBitmap(full,null,Rect(0,0,sw,sh),Paint(Paint.FILTER_BITMAP_FLAG))
        val pixels=IntArray(sw*sh)
        val temp=IntArray(pixels.size)
        soft.getPixels(pixels,0,sw,0,0,sw,sh)
        val radius = (min(sw,sh)/24).coerceIn(2,12)
        fun pass(src:IntArray,dst:IntArray,width:Int,height:Int) {
            val n=2*radius+1
            for (y in 0 until height) {
                var r=0; var g=0; var b=0
                fun sum(x:Int,sign:Int) {
                    val color=src[y*width+x.coerceIn(0,width-1)]
                    r+=Color.red(color)*sign; g+=Color.green(color)*sign; b+=Color.blue(color)*sign
                }
                for (i in -radius..radius) sum(i,1)
                for (x in 0 until width) {
                    dst[x*height+y]=Color.rgb(r/n,g/n,b/n)
                    sum(x-radius,-1); sum(x+radius+1,1)
                }
            }
        }
        repeat(2) {
            job.ensureActive()
            pass(pixels,temp,sw,sh)
            pass(temp,pixels,sh,sw)
        }
        job.ensureActive()
        val bright=pixels.count { Color.green(it)*6+Color.red(it)*3+Color.blue(it)>1700 } > pixels.size/3
        soft.setPixels(pixels,0,sw,0,0,sw,sh)
        // Keep the soft glass and dimmed transition samples in their original
        // colors. Apply the static readability shade once, off the frame path.
        val paper=key==Preset.Koi.wall
        val shaded=(bright && !paper) || isPhoto
        if (shaded) {
            val brush=Paint().apply {
                shader=LinearGradient(0f,0f,0f,h.toFloat(),
                    intArrayOf(0x82000000.toInt(),0x54000000,0x63000000),null,Shader.TileMode.CLAMP)
            }
            Canvas(full).drawRect(0f,0f,w.toFloat(),h.toFloat(),brush)
        }
        // Both preset drawings and the center-cropped JPEG fill the viewport.
        full.setHasAlpha(false)
        // Combine defocus and theme tint once on the small wallpaper, saving
        // a full-screen blend during every library and search transition.
        dim=soft.copy(Bitmap.Config.ARGB_8888,true)
        val shade=Preset.forWall(key).shade
        Canvas(dim).drawColor(Color.argb(if(paper) 190 else 107, (shade.red*255).roundToInt(),
            (shade.green*255).roundToInt(), (shade.blue*255).roundToInt()))
        job.ensureActive()
        val lens=if (Build.VERSION.SDK_INT>=33) {
            val dw=(w/2).coerceAtLeast(1)
            val dh=(h/2).coerceAtLeast(1)
            val d=createBitmap(dw,dh)
            detail=d
            Canvas(d).drawBitmap(full,null,Rect(0,0,dw,dh),Paint(Paint.FILTER_BITMAP_FLAG))
            d.setHasAlpha(false)
            runCatching { Lens(soft,d,width,height,shaded) }.getOrNull().also {
                if (it==null) { d.recycle(); detail=null }
            }
        } else null
        job.ensureActive()
        full.prepareToDraw()
        soft.prepareToDraw()
        dim.prepareToDraw()
        detail?.prepareToDraw()
        return Wallpaper(full,soft,dim,bright,lens,isPhoto,key,IntSize(width,height))
    } catch (t: Throwable) {
        soft.recycle()
        dim?.recycle()
        detail?.recycle()
        throw t
    }
}

// Original layered seascape. Coordinates stay normalized to the viewport.
private fun tide(c: Canvas,light:Boolean) {
    c.scale(c.width/400f,c.height/880f)
    val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    fun colors(s:String)=s.split(" ").map { "#$it".toColorInt() }.toIntArray()
    fun fill(path:Path,start:Float,end:Float,dark:String,day:String,x:Float=0f) {
        p.shader=LinearGradient(0f,start,x,end,colors(if(light)day else dark),null,Shader.TileMode.CLAMP)
        c.drawPath(path,p)
        if (start>0f) {
            // Recess the edge and feather the light back into the lower fold.
            c.withClip(path) {
                p.shader=LinearGradient(0f,start,370f,end,
                    colors(if(light)"BCFFFFFF 5AFFFDF2 B3CAFCFF" else "8CE9FEFF 40FFFFFF 9BA9F8FF"),null,Shader.TileMode.CLAMP)
                p.style=Paint.Style.STROKE
                p.strokeWidth=17f
                p.maskFilter=BlurMaskFilter(18f,BlurMaskFilter.Blur.NORMAL)
                drawPath(path,p)
                p.maskFilter=null
                p.strokeWidth=1.35f
                drawPath(path,p)
                p.style=Paint.Style.FILL
            }
        }
    }
    fun glow(x:Float,y:Float,r:Float,a:String,b:String) {
        val col=("#"+if(light)b else a).toColorInt()
        p.shader=RadialGradient(x,y,r,col,col and 0xffffff,Shader.TileMode.CLAMP)
        c.drawCircle(x,y,r,p)
    }
    fun wave(y:Float,block:Path.()->Unit)=Path().apply {
        moveTo(-5f,y); block(); rLineTo(45f,0f); lineTo(451f,920f); lineTo(-51f,920f); lineTo(-51f,y); close()
    }
    fill(wave(-5f){lineTo(405f,-5f)},0f,660f,"101939 273676 655ABE B47DCF FFC7AA","386AC5 76BBF4 B1DCFF FAE1DB FFC0A2",130f)
    glow(355f,272f,315f,"885EAAFF","99D6FFFF")
    glow(10f,485f,227f,"9BFA709C","80FF968C")
    fill(wave(523f){cubicTo(145f,531f,292f,450f,405f,286f)},359f,573f,"728FEA D1A2FA FF989D","B1E2FF FFC6CB FFF2D1",110f)
    glow(136f,558f,175f,"CCFFE6B5","CFFFF9C8")
    fill(wave(427f){cubicTo(127f,510f,130f,625f,405f,630f)},455f,640f,"FBA8C9 A268D2 4047BE","FFE3EB F5ABCB AB93ED",40f)
    fill(wave(605f){cubicTo(100f,582f,254f,561f,405f,421f)},480f,680f,"FFE2C1 DCA3F7 8F78FF 4047E0","FFFFFF FFC1CF B799FF 7767E3",30f)
    fill(wave(575f){cubicTo(150f,644f,307f,471f,405f,478f)},478f,677f,"DDDBFF 948BFF 4159EE 102B9A","E8F9FF 99CDFF 5E8DE2 6863CF",65f)
    fill(wave(522f){cubicTo(83f,528f,128f,691f,405f,625f)},519f,760f,"8DDFFF 456FEF 2035B7 0B1E76","F2FFFE 81E4FC 6592EA 173599",98f)
    fill(wave(732f){cubicTo(183f,633f,279f,683f,405f,554f)},541f,805f,"58C6F6 3FDCEB 174BE2 111A69","C1FFFF 31CEFE 168CE8 2057AB",86f)
    glow(306f,706f,131f,"9920FFF8","99BBFFFF")
    fill(wave(692f){cubicTo(124f,703f,284f,845f,405f,700f)},679f,917f,"498BFB 1A42B5 081646","95CFFF 3673E2 182889",70f)
    glow(391f,849f,238f,"AA00AAEB","AA75F7FF")
    glow(7f,879f,181f,"992D19B7","995B59ED")
    // A low sweep of light crosses the dock so the lens can pick up the fold.
    fill(wave(837f){cubicTo(128f,734f,266f,904f,405f,746f)},783f,906f,"668FFD 2238BD 081D72","A2EFFF 4385FA 253EBC",48f)
    glow(65f,821f,180f,"A356D9FF","AD88F3FF")
    glow(307f,860f,146f,"934E15F2","A8A779FF")
}
