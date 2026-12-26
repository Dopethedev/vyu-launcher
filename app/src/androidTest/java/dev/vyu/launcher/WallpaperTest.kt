package dev.vyu.launcher

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class WallpaperTest {
    @Test fun importAndFallback() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val source=File(context.cacheDir,"source.png")
        for (color in listOf(Color.WHITE,Color.BLACK)) {
            val bitmap=Bitmap.createBitmap(128,256,Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            val name=requireNotNull(storePhoto(context) { source.inputStream() })
            source.delete()
            val result=prepare(context,name,360,800)
            assertEquals(color==Color.WHITE,result.bright)
            assertTrue(result.isPhoto)
            assertEquals(color,result.soft.getPixel(10,10))
            if (color==Color.WHITE) {
                // The 51%, 33%, 39% darkening stops are baked into the display
                // image only. The untinted glass sample remains white.
                for ((y,expected) in listOf(0 to 125,400 to 171,799 to 156)) {
                    assertTrue(kotlin.math.abs(Color.red(result.image.getPixel(100,y))-expected)<=2)
                }
            }
            assertEquals(45,result.soft.width)
            assertEquals(100,result.soft.height)
            assertEquals(Build.VERSION.SDK_INT>=33,result.lens!=null)
            assertTrue(PhotoVault(context).delete(name))
            assertNotNull(prepare(context,name,360,800).image)
        }
        assertNull(importPhoto(context,Uri.fromFile(source)))
        val tide=prepare(context,"tide",360,800)
        val dawn=prepare(context,"dawn",360,800)
        assertNotEquals(tide.image.getPixel(20,20),dawn.image.getPixel(20,20))
    }

    @Test fun orientationAndInvalidInput() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val source=File(context.cacheDir,"test-orientation.jpg")
        val bitmap=Bitmap.createBitmap(320,160,Bitmap.Config.ARGB_8888)
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG,95,it) }
        ExifInterface(source.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION,"6")
            setAttribute(ExifInterface.TAG_ARTIST,"Test marker")
            setLatLong(20.0,10.0)
            saveAttributes()
        }
        assertNull(importPhoto(context,Uri.fromFile(source)))
        val result=requireNotNull(storePhoto(context) { source.inputStream() })
        val bytes=requireNotNull(PhotoVault(context).read(result))
        val raw=ExifInterface(source.path)
        assertNotNull(raw.latLong)
        assertEquals("Test marker",raw.getAttribute(ExifInterface.TAG_ARTIST))
        val exif=ExifInterface(bytes.inputStream())
        assertNull(exif.latLong)
        assertNull(exif.getAttribute(ExifInterface.TAG_ARTIST))
        assertEquals(ExifInterface.ORIENTATION_UNDEFINED,
            exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_UNDEFINED))
        val rotated=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size)
        assertEquals(160,rotated.width)
        assertEquals(320,rotated.height)
        source.delete()
        assertTrue(PhotoVault(context).delete(result))
        assertNull(storePhoto(context) { "broken".byteInputStream() })
        assertNull(storePhoto(context) { throw SecurityException() })
        assertTrue(context.filesDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }
}
