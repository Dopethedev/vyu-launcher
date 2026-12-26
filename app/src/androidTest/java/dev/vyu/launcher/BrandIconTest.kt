package dev.vyu.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class BrandIconTest {
    // Render individual layers in vector coordinates, independent of the OEM mask.
    private fun render(layer: Drawable): Bitmap {
        val image = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
        layer.setBounds(0, 0, 180, 180)
        layer.draw(Canvas(image))
        return image
    }

    private fun checkShape(image: Bitmap) {
        assertEquals("Left stroke", 255, Color.alpha(image.getPixel(65, 70)))
        assertEquals("Rising stroke", 255, Color.alpha(image.getPixel(102, 98)))
        assertEquals("Dot", 255, Color.alpha(image.getPixel(111, 61)))
        assertEquals("Open counter", 0, Color.alpha(image.getPixel(87, 72)))
        assertEquals("Clear surroundings", 0, Color.alpha(image.getPixel(45, 115)))
    }

    @Test fun manifestIconHasSeparateArtworkAndBackground() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val icon = context.getDrawable(context.applicationInfo.icon) as AdaptiveIconDrawable
        val background = render(requireNotNull(icon.background))
        assertEquals(Color.rgb(208, 255, 66), background.getPixel(90, 90))
        val foreground = render(requireNotNull(icon.foreground))
        assertEquals(Color.rgb(16, 18, 15), foreground.getPixel(65, 70))
        checkShape(foreground)
        if (Build.VERSION.SDK_INT >= 33) checkShape(render(requireNotNull(icon.monochrome)))
    }
}
