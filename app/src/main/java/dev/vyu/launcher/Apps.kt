package dev.vyu.launcher

import android.app.Activity
import android.app.ActivityOptions
import android.content.*
import android.content.pm.LauncherApps
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import android.util.LruCache
import android.widget.Toast
import java.lang.ref.WeakReference
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class App(val id: String, val label: String, val category: Int, val component: ComponentName, val version: String)
data class Artwork(val full: Bitmap, val mono: Bitmap?, val tones: IconTones? = null) {
    val fullImage: ImageBitmap by lazy(LazyThreadSafetyMode.NONE) { full.asImageBitmap() }
    val monoImage: ImageBitmap? by lazy(LazyThreadSafetyMode.NONE) { mono?.asImageBitmap() }
}
data class IconTones(val plate: Int, val ink: Int)

// When the app lacks a monochrome layer, separate a simple plate and foreground
// by contrast. Use a tiny sample on the decoder thread, never during a frame.
// Busy plates, low contrast and marks spanning both sides of the background
// brightness keep the original detail. No additional bitmap is cached.
internal fun sampleTones(image: Bitmap): IconTones? {
    if (image.width < 12 || image.width != image.height) return null
    val n=image.width
    val plate=image[1,1]
    if(Color.alpha(plate)!=255) return null
    fun tone(rgb: Int)=(Color.red(rgb)*22+Color.green(rgb)*67+Color.blue(rgb)*11)/100
    // Allow subtle factory gradients, but reject artwork that fills the corners.
    fun onPlate(rgb:Int) = Color.alpha(rgb)==255 &&
        kotlin.math.abs(Color.red(rgb)-Color.red(plate))<=16 &&
        kotlin.math.abs(Color.green(rgb)-Color.green(plate))<=16 &&
        kotlin.math.abs(Color.blue(rgb)-Color.blue(plate))<=16
    val top=image[n-2,1]
    val left=image[1,n-2]
    val end=image[n-2,n-2]
    if(!onPlate(top) || !onPlate(left) || !onPlate(end)) return null
    val middle=(tone(plate)+tone(top)+tone(left)+tone(end))/4
    var light=middle
    var dark=middle
    var visible=0
    val row=IntArray(n)
    for(y in 1..11) {
        image.getPixels(row,0,n,0,n*y/12,n,1)
        for(x in 1..11) {
            val v=tone(row[n*x/12])
            light=maxOf(light,v)
            dark=minOf(dark,v)
            if(kotlin.math.abs(v-middle)>25) visible++
        }
    }
    if(visible !in 6..100 || minOf(light-middle,middle-dark)*2 > maxOf(light-middle,middle-dark)) return null
    val ink=if(light-middle > middle-dark) light else dark
    if(kotlin.math.abs(ink-middle)<48) return null
    val threshold=if(ink>middle) maxOf(tone(plate),tone(top),tone(left),tone(end))
        else minOf(tone(plate),tone(top),tone(left),tone(end))
    return IconTones(threshold,ink)
}

internal fun cleanAppLabel(raw: CharSequence?, fallback: String): String =
    raw?.toString()?.trim { it <= ' ' || it == '\u00A0' || it == '\u200B' || it == '\uFEFF' }
        ?.ifEmpty { fallback } ?: fallback

internal fun <T> sameCatalogContent(
    firstLocale: Locale,
    firstList: List<T>,
    secondLocale: Locale,
    secondList: List<T>
): Boolean = firstLocale == secondLocale && firstList == secondList

class Catalog(val list: List<App>, val locale: Locale) {
    val byId = list.associateBy(App::id)
    val search = SearchIndex(list, locale, App::label)
    fun sameContent(other: Catalog): Boolean =
        sameCatalogContent(locale, list, other.locale, other.list)
}

class Apps(val context: Context) {
    private val pm = context.packageManager
    val launcher = context.getSystemService(LauncherApps::class.java)
    val user = android.os.Process.myUserHandle()
    private val lowRam = context.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice
    private val cache = object : LruCache<App, Artwork>((if (lowRam) 8 else 16) * 1024 * 1024) {
        override fun sizeOf(key: App, value: Artwork) =
            value.full.allocationByteCount + (value.mono?.allocationByteCount ?: 0)
    }
    // Compose may still display an icon after the LRU evicts it. Reuse that
    // same raster in Search, Library and folders without keeping it alive.
    // Key by id and version so catalog rebuilds do not drop live weak entries.
    private val live = HashMap<String, WeakReference<Artwork>>()
    private fun artworkKey(app: App) = "${app.id}|${app.version}"
    private fun pruneLiveLocked() {
        val iterator = live.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.get() == null) iterator.remove()
        }
    }
    // Package generations also invalidate the remember() state of visible icons.
    private val generations = mutableMapOf<String,Long>()
    private var nextVersion = 0L
    suspend fun list(previous: List<App>, changed: Set<String>?): Catalog = withContext(Dispatchers.IO) {
        val locale = Locale.getDefault()
        val config = context.resources.configuration
        val qualifier = "$locale:${config.uiMode}:${config.densityDpi}:"
        val serial = context.getSystemService(UserManager::class.java).getSerialNumberForUser(user)
        val entries = ArrayList<App>()
        if (changed != null) previous.filterTo(entries) { it.component.packageName !in changed }
        fun query(pkg: String?) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
            for (item in pm.queryIntentActivities(intent,0)) {
                val info = item.activityInfo
                if (!info.exported || info.packageName == context.packageName) continue
                val name = ComponentName(info.packageName,info.name)
                val generation = synchronized(generations) { generations[info.packageName] ?: 0L }
                val label = cleanAppLabel(runCatching { item.loadLabel(pm) }.getOrNull(), info.packageName)
                entries.add(App("$serial:${name.flattenToString()}",label,info.applicationInfo.category,
                    name,qualifier + generation + ":" + info.applicationInfo.sourceDir + "#" + info.iconResource))
            }
        }
        if (changed == null) query(null) else changed.forEach(::query)
        val collator = Collator.getInstance(locale)
        Catalog(entries.distinctBy(App::id).sortedWith { a,b -> collator.compare(a.label,b.label) },locale)
    }
    fun cached(app: App): Artwork? = cache.get(app) ?: synchronized(live) {
        val key = artworkKey(app)
        live[key]?.get() ?: run {
            live.remove(key)
            null
        }
    }
    private val decoders = Dispatchers.IO.limitedParallelism(if (lowRam) 2 else 3)
    private val decodeLocks = Array(32) { Mutex() }
    suspend fun icon(app: App): Artwork? = withContext(decoders) {
        // Parallel requests for one cold icon share the first successful rasterization.
        decodeLocks[app.hashCode() and 31].withLock { cached(app) ?: decode(app) }
    }
    private fun decode(app: App): Artwork? = runCatching {
            val icon = pm.getActivityIcon(app.component)
            val size = (context.resources.displayMetrics.density * 68).toInt().coerceIn(96,216)
            fun bitmap() = createBitmap(size,size)
            val result = bitmap()
            val canvas = Canvas(result)
            var mono: Bitmap? = null
            if (icon is AdaptiveIconDrawable) {
                val border = size / 4
                fun layer(d: android.graphics.drawable.Drawable?, target: Canvas) {
                    d?.setBounds(-border,-border,size+border,size+border)
                    d?.draw(target)
                }
                layer(icon.background,canvas)
                layer(icon.foreground,canvas)
                if (Build.VERSION.SDK_INT >= 33) icon.monochrome?.let { drawable ->
                    // Let OEM drawables composite normally, then keep only
                    // the coverage used by IconFinish's SrcIn tint.
                    val source = bitmap().also { layer(drawable, Canvas(it)) }
                    mono = try { source.extractAlpha() } catch (_: RuntimeException) { source }
                    if (mono !== source) source.recycle()
                }
            } else {
                canvas.drawColor(Color.WHITE)
                val inset = size/12
                icon.setBounds(inset,inset,size-inset,size-inset)
                icon.draw(canvas)
            }
            val tones=if(mono==null) sampleTones(result) else null
            result.prepareToDraw()
            mono?.prepareToDraw()
            Artwork(result,mono,tones).also {
                synchronized(live) {
                    if (live.size > 256) pruneLiveLocked()
                    live[artworkKey(app)] = WeakReference(it)
                }
                cache.put(app,it)
            }
        }.getOrNull()

    fun changed(pkg: String) {
        synchronized(generations) { generations[pkg] = ++nextVersion }
    }
    fun trim(background: Boolean) {
        if (background) cache.evictAll() else cache.trimToSize(cache.maxSize()/2)
        synchronized(live) { pruneLiveLocked() }
    }

    fun open(activity: Activity, app: App, bounds: Rect, refresh: () -> Unit) {
        try {
            val options = ActivityOptions.makeScaleUpAnimation(activity.window.decorView,
                bounds.left,bounds.top,bounds.width(),bounds.height())
            launcher.startMainActivity(app.component,user,bounds,options.toBundle())
        } catch (_: RuntimeException) {
            Toast.makeText(activity,R.string.unavailable,Toast.LENGTH_SHORT).show()
            refresh()
        }
    }
}
