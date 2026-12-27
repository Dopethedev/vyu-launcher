package dev.vyu.launcher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class ThemeRenderTest {
    @Test fun detectSimplePlatesWithoutFlatteningBusyIcons() {
        val image=Bitmap.createBitmap(120,120,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(image)
        fun plate(background:Int, ink:Int) {
            canvas.drawColor(background)
            canvas.drawRect(30f,30f,90f,90f,Paint().apply { color=ink })
        }
        plate(Color.BLACK,Color.WHITE)
        assertEquals(IconTones(0,255),sampleTones(image))
        plate(Color.WHITE,Color.BLACK)
        assertEquals(IconTones(255,0),sampleTones(image))
        image.setPixel(1,1,Color.RED)
        assertNull(sampleTones(image))
        plate(Color.GRAY,Color.GRAY)
        assertNull(sampleTones(image))
        plate(Color.GRAY,Color.WHITE)
        canvas.drawRect(41f,41f,70f,70f,Paint().apply { color=Color.BLACK })
        assertNull(sampleTones(image))
    }

    @Test fun namesAreDistinctAndControlsHaveContrast() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val names = mutableSetOf<String>()
        for (preset in Preset.entries) {
            val name = context.getString(preset.label)
            assertTrue(preset.wall, name.isNotBlank() && names.add(name))
            preset.plate?.let {
                val contrast = ColorUtils.calculateContrast(it.ink.toArgb(), it.paper.toArgb())
                assertTrue("Icon contrast on $name is $contrast", contrast >= 4.5)
            }
            val accent = preset.accent.toArgb()
            val shade = preset.shade.toArgb()
            assertTrue("Accent text on $name", ColorUtils.calculateContrast(accent, shade) >= 4.5)
            assertTrue("Button label on $name", ColorUtils.calculateContrast(Color.BLACK, accent) >= 4.5)
        }
    }

    // A few fixed pixels can be identical on dark backgrounds. Sample the
    // whole crop so that a blank or shared fallback cannot pass as artwork.
    private fun sample(bitmap: Bitmap, tag: String): List<Int> {
        val colors = List(16 * 24) { i ->
            val x = (2 * (i % 16) + 1) * bitmap.width / 32
            val y = (2 * (i / 16) + 1) * bitmap.height / 48
            bitmap.getPixel(x, y)
        }
        assertTrue("Transparent area on $tag", colors.all { Color.alpha(it) == 255 })
        assertTrue("Flat artwork on $tag", colors.toSet().size > 8)
        return colors
    }

    // Compare broad regions to tolerate blur, resampling and WebP quantization.
    private fun palette(bitmap: Bitmap): List<Int> {
        val small = Bitmap.createScaledBitmap(bitmap, 27, 40, true)
        val totals = IntArray(3 * 5 * 3)
        for (y in 0 until 40) for (x in 0 until 27) {
            val i = ((y / 8) * 3 + x / 9) * 3
            val rgb = small.getPixel(x, y)
            totals[i] += Color.red(rgb)
            totals[i + 1] += Color.green(rgb)
            totals[i + 2] += Color.blue(rgb)
        }
        return totals.map { it / (9 * 8) }
    }

    @Test fun previewsMatchTheCorrespondingHomeArtwork() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val previews = thumbnails(context)
        assertEquals(Preset.entries.toSet(), previews.keys)
        val palettes = previews.mapValues { (preset, preview) ->
            assertEquals(216, preview.width)
            assertEquals(324, preview.height)
            sample(preview, preset.wall)
            palette(preview)
        }
        for (preset in Preset.entries) {
            // The soft buffer retains the original tones before readability shading.
            val wall = prepare(context, preset.wall, 216, 324)
            val reference = palette(wall.soft)
            val errors = palettes.mapValues { (_, colors) ->
                reference.indices.sumOf { abs(reference[it] - colors[it]) }
            }
            val own = errors.getValue(preset)
            assertTrue("Unrelated preview for $preset", own < 24 * reference.size)
            assertTrue("Mismatched or duplicate preview for $preset",
                errors.all { (other, error) -> other == preset || own < error })
        }
    }

    @Test fun studioNativeSizeKeepsEveryPixel() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (preset in Preset.entries.filter { it.group == ThemeGroup.Studio }) {
            val native = prepare(context, preset.wall, 1080, 2400)
            val expected = requireNotNull(BitmapFactory.decodeResource(context.resources, preset.art,
                BitmapFactory.Options().apply { inScaled = false }))
            try {
                assertTrue(preset.wall, native.image.isMutable)
                assertFalse(preset.wall, native.image.hasAlpha())
                assertEquals(Bitmap.Config.ARGB_8888, native.image.config)
                assertTrue("Native art changed for " + preset.wall, expected.sameAs(native.image))
            } finally {
                expected.recycle()
                native.image.recycle()
                native.soft.recycle()
                native.dim.recycle()
            }
        }
    }

    @Test fun studioCaptionContrastOnPortrait() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        for(preset in Preset.entries.filter { it.group==ThemeGroup.Studio }) {
            val print=prepare(context, preset.wall, 360,800)
            val ink=if(preset==Preset.Koi) 0xff211c18.toInt() else Color.WHITE
            // Three upper text rows with the Android 15 gesture insets.
            for (start in listOf(99,200,301)) for(y in start..start+16) for(x in 16..344 step 5) {
                val ratio=ColorUtils.calculateContrast(ink,print.image.getPixel(x,y))
                assertTrue("$preset at ($x,$y) contrast $ratio", ratio>=4.5)
            }
        }
    }

    @Test fun renderBothOrientationsAndCompactPortrait() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for ((w, h) in listOf(360 to 800, 800 to 360, 144 to 240)) {
            val seen = mutableSetOf<List<Int>>()
            for (preset in Preset.entries) {
                val wall = prepare(context, preset.wall, w, h)
                assertFalse(wall.isPhoto)
                assertEquals(w, wall.image.width)
                assertEquals(h, wall.image.height)
                for (buffer in listOf(wall.dim, wall.soft)) {
                    assertEquals(w / 8, buffer.width)
                    assertEquals(h / 8, buffer.height)
                }
                val tag = "${preset.wall} ${w}x$h"
                assertTrue("Duplicate artwork on $tag", seen.add(sample(wall.image, tag)))
            }
        }
    }
}
