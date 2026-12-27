package dev.vyu.launcher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class IconCacheTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixture = App("fixture", "Vyu", -1, ComponentName(context, MainActivity::class.java), "1")

    @Test fun concurrentRequestsAndHiddenUiReuseLivePixelsButRespectVersion() = runBlocking {
        val apps = Apps(context)
        val requests = List(6) { async { apps.icon(fixture) } }.awaitAll()
        val visible = requireNotNull(requests.first())
        for (result in requests) assertSame(visible, result)
        apps.trim(true)
        assertSame(visible, apps.cached(fixture.copy()))
        assertSame(visible, apps.icon(fixture))
        assertNull(apps.cached(fixture.copy(version = "2")))
        assertFalse(visible.full.isRecycled)
    }

    private fun tinted(art: Artwork, edge: Int, finish: IconFinish): Bitmap {
        val out = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr,
            androidx.compose.ui.graphics.Canvas(out.asImageBitmap()), Size(edge.toFloat(), edge.toFloat())) {
            drawRect(finish.base)
            drawImage(requireNotNull(art.mono).asImageBitmap(), dstSize = IntSize(edge, edge),
                colorFilter = finish.filter(art))
        }
        return out
    }

    @Test fun monochromeCoverageSavesMemoryWithIdenticalTintedPixels() = runBlocking {
        org.junit.Assume.assumeTrue("Adaptive monochrome layers require Android 13", Build.VERSION.SDK_INT >= 33)
        val loaded = requireNotNull(Apps(context).icon(fixture))
        val mask = requireNotNull(loaded.mono)
        val icon = context.packageManager.getActivityIcon(fixture.component) as AdaptiveIconDrawable
        val size = loaded.full.width
        val border = size / 4
        val source = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        try {
            requireNotNull(icon.monochrome).apply {
                setBounds(-border, -border, size + border, size + border)
                draw(Canvas(source))
            }
            assertEquals(Bitmap.Config.ALPHA_8, mask.config)
            assertTrue(mask.allocationByteCount < source.allocationByteCount / 3)
            val before = loaded.copy(mono = source)
            for (preset in listOf(Preset.Koi, Preset.Himal, Preset.Orbit)) {
                val finish = IconFinish(preset.finish, preset.hue ?: 0, false, preset.opacity, preset.plate)
                for (edge in listOf(size, 41, 117)) {
                    val old = tinted(before, edge, finish)
                    val current = tinted(loaded, edge, finish)
                    try { assertTrue("Tint changed for $preset at $edge px", old.sameAs(current)) }
                    finally { old.recycle(); current.recycle() }
                }
            }
        } finally { source.recycle() }
    }
}
