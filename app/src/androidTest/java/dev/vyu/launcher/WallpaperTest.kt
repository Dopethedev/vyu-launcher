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
    @Test fun rapidReversalBorrowsOnlyLiveBuiltInsInOnePreview() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val index=PreviewWalls()
        val first=prepare(context,"himal",180,400)
        val second=prepare(context,"koi",180,400)
        val third=prepare(context,"apex",180,400)
        index.publish("tide",first.key,first)
        // The next selection is decoding. Home still displays the last image.
        index.trim("tide",second.key,true)
        assertNull(index[first.key])
        assertSame(first,index.livePreset(first.key))
        index.publish("tide",second.key,second)
        // The outgoing side of the fade is also still in use.
        index.trim("tide",first.key,true)
        assertSame(first,index.livePreset(first.key))
        assertSame(second,index.livePreset(second.key))
        index.publish("tide",first.key,first)
        index.trim("tide",third.key,true)
        index.publish("tide",third.key,third)
        assertNull(index.livePreset(second.key))
        assertSame(first,index.livePreset(first.key))
        assertNull(PreviewWalls().livePreset(first.key))
        index.trim("tide","tide",false)
        assertNull(index.livePreset(first.key))
        assertNull(index.livePreset(third.key))
        assertFalse(second.image.isRecycled)
    }

    @Test fun savedWallpaperSurvivesPreviewWithoutRetainingOlderChoices() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val index=PreviewWalls()
        val original=prepare(context,"tide",180,400)
        val choice=prepare(context,"dawn",180,400)
        val alternate=prepare(context,"orbit",180,400)
        index.publish("tide","tide",original)
        index.publish("tide","dawn",choice)
        index.trim("tide","orbit",true)
        assertNull(index["dawn"])
        index.publish("tide","orbit",alternate)
        assertSame(alternate,index["orbit"])
        index.trim("tide","tide",false)
        assertSame(original,index["tide"])
        assertNull(index["orbit"])
        // Committing changes which image must remain available for Cancel.
        index.publish("tide","dawn",choice)
        index.trim("dawn","dawn",false)
        index.publish("dawn","orbit",alternate)
        assertNull(index["tide"])
        assertSame(choice,index["dawn"])
        // The outgoing layer may still be on screen while it fades.
        assertFalse(original.image.isRecycled)
        val missing="sky-${java.util.UUID.randomUUID()}.jpg"
        index.publish("dawn",missing,prepare(context,missing,180,400))
        assertNull(index[missing])
        assertNull(index.livePreset(missing))
    }

    @Test fun exactPhotoSizeKeepsAnOpaqueLiveImageAndUnshadedGlass() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val white=Bitmap.createBitmap(360,800,Bitmap.Config.ARGB_8888)
        white.eraseColor(Color.WHITE)
        val bytes=java.io.ByteArrayOutputStream().use {
            white.compress(Bitmap.CompressFormat.JPEG,95,it)
            it.toByteArray()
        }
        white.recycle()
        val name=requireNotNull(storePhoto(context) { bytes.inputStream() })
        try {
            val photo=prepare(context,name,360,800)
            assertTrue(photo.isPhoto)
            assertTrue(photo.image.matchesViewport(360,800))
            assertFalse(photo.image.matchesViewport(800,360))
            assertFalse(photo.image.isRecycled)
            assertEquals(Color.WHITE,photo.soft.getPixel(20,20))
            assertTrue(Color.red(photo.image.getPixel(180,400)) in 169..173)
            val index=PreviewWalls()
            index.publish("tide",name,photo)
            index.trim("tide","dawn",true)
            assertNull(index[name])
            assertNull(index.livePreset(name))
        } finally { PhotoVault(context).delete(name) }
        Unit
    }

    @Test fun editExitDropsOnlyUnrelatedCardsAndLeavesLivePixelsIntact() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        trimThumbnails(true)
        val images=thumbnails(context,listOf(Preset.Koi,Preset.Himal,Preset.Orbit,Preset.Tide))
        retainCollection(ThemeGroup.Classics)
        assertSame(images[Preset.Tide],cachedThumbnail(Preset.Tide))
        assertSame(images[Preset.Orbit],cachedThumbnail(Preset.Orbit))
        assertNull(cachedThumbnail(Preset.Koi))
        assertNull(cachedThumbnail(Preset.Himal))
        assertTrue(images.values.none { it.isRecycled })
        trimThumbnails(true)
    }

    @Test fun thumbnailCacheRespondsToMemoryPressure() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        trimThumbnails(true)
        val rendered=thumbnails(context)
        val live=Preset.entries.filter { cachedThumbnail(it)!=null }
        assertTrue(live.size in 4..8)
        trimThumbnails(false)
        assertEquals(4,Preset.entries.count { cachedThumbnail(it)!=null })
        trimThumbnails(true)
        assertTrue(Preset.entries.none { cachedThumbnail(it)!=null })
        assertTrue(rendered.values.none { it.isRecycled })
    }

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
