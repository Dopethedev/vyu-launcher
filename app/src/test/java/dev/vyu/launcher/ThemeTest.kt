package dev.vyu.launcher

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import java.io.*
import org.junit.Assert.*
import org.junit.Test

class ThemeTest {
    @Test fun koiPlateStaysRoundOnMiniaturesAndLargeIcons() {
        val disc=requireNotNull(Preset.Koi.plate).shape
        for(px in listOf(0f, 12f, 29f, 64f, 127f, 208f, 512f)) {
            val bounds=Size(px,px)
            val radius=disc.topStart.toPx(bounds,Density(1f))
            assertTrue(radius>=0f)
            if(px>0f) assertTrue(radius<px/2f && px/2f-radius<=.063f)
            assertEquals(radius,disc.bottomEnd.toPx(bounds,Density(3f)),0f)
        }
        // Fractional pixel sizes (e.g. 60 dp at 337 dpi = 126.375 px) must stay
        // below half of the integer outline width so Android never clamps to an oval.
        for(px in listOf(29.48f, 60.4f, 126.375f, 143.225f)) {
            val radius=disc.topStart.toPx(Size(px,px),Density(1f))
            assertTrue(radius < kotlin.math.round(px) / 2f)
        }
        for(preset in listOf(Preset.Himal,Preset.Apex,Preset.Echo)) {
            val plate=requireNotNull(preset.plate)
            assertEquals(plate.radius.toFloat(),plate.shape.topStart.toPx(Size(100f,120f),Density(2f)),.001f)
        }
    }

    @Test fun barContrastFollowsTheVisibleWallpaperDuringFadeAndCancel() {
        assertFalse(paperBars(null,null,1f))
        assertTrue(paperBars(null,"koi",0f))
        assertFalse(paperBars("apex","koi",.49f))
        assertTrue(paperBars("apex","koi",.5f))
        assertTrue(paperBars("koi","echo",.1f))
        assertFalse(paperBars("koi","echo",.9f))
        assertFalse(paperBars("tide","sky-example.jpg",1f))
    }

    @Test fun catalogKeepsSavedKeysAndSeparatesBuiltInsFromPhotoHistory() {
        val legacy = mapOf("tide" to Preset.Tide, "dawn" to Preset.Dawn,
            "volt" to Preset.Volt, "orbit" to Preset.Orbit)
        legacy.forEach { (key, preset) -> assertEquals(key, preset.wall) }
        assertTrue(Preset.entries.size >= legacy.size + 6)
        assertEquals(Preset.entries.size, Preset.entries.map { it.wall }.distinct().size)

        val slots = listOf(Tile("a"), null, null, null)
        val photo = Layout(slots, Look(wall = "sky-local.jpg"))
        val history = History()
        for (preset in Preset.entries) {
            assertTrue(preset.wall.isNotBlank())
            val builtIn = photo.copy(look = preset.applyTo(photo.look))
            assertEquals(listOf(preset), Preset.entries.filter { it.matches(builtIn.look) })
            history.record(builtIn)
            history.record(photo)
            assertEquals(setOf(photo.look.wall), history.photoNames())
            history.forgetPhotos()
            assertTrue(history.photoNames().isEmpty())
            assertEquals("tide", history.undo()?.look?.wall)
            assertEquals(builtIn, history.undo())
        }
    }

    @Test fun presetsAreReversibleAndPreserveUserPreferences() {
        val saved=Look(Finish.Dark,130,true,"sky-a.jpg",true,58,
            showStatus=false,chargeAnimation=false,protectPhotos=false,hideBeforeTyping=true,
            dragOnlyEditing=true)
        val home=Layout(listOf(Tile("a"),null,null,null,Tile("#1","Apps",listOf("b","c"))),saved)
        for(preset in Preset.entries) {
            val next=home.copy(look=preset.applyTo(saved))
            assertEquals(preset.wall,next.look.wall)
            assertEquals(preset.finish,next.look.style)
            assertEquals(preset.opacity,next.look.opacity)
            assertEquals(saved.large,next.look.large)
            assertEquals(saved.reduced,next.look.reduced)
            assertEquals(saved.showStatus,next.look.showStatus)
            assertEquals(saved.chargeAnimation,next.look.chargeAnimation)
            assertEquals(saved.protectPhotos,next.look.protectPhotos)
            assertEquals(saved.hideBeforeTyping,next.look.hideBeforeTyping)
            assertEquals(saved.dragOnlyEditing,next.look.dragOnlyEditing)
            assertEquals(preset.hue ?: saved.hue,next.look.hue)
            assertSame(home.slots,next.slots)
            assertTrue(preset.matches(next.look))
            assertEquals(next.look,preset.applyTo(next.look))
            val bytes=ByteArrayOutputStream()
            next.encode(DataOutputStream(bytes))
            val restored=Layout.decode(DataInputStream(bytes.toByteArray().inputStream()))
            assertEquals(next,restored)
            assertEquals(preset,Preset.forWall(restored.look.wall))
            val history=History()
            history.record(home)
            assertEquals(home,history.undo())
        }
    }

    @Test fun studioInkSurvivesWallpaperOnlyAndUndo() {
        val original=Layout(listOf(Tile("a"),null,null,null),Look(style=Finish.Clear))
        val studio=Preset.entries.filter { it.group==ThemeGroup.Studio }
        assertEquals(4,studio.size)
        assertEquals(4,studio.map { it.plate?.radius }.distinct().size)
        for(preset in studio) {
            val chosen=preset.applyTo(original.look)
            assertNotNull(preset.plate)
            assertEquals(preset.plate,chosen.plate)
            assertFalse(preset.matches(chosen.copy(iconSet="")))
            assertNull(chosen.copy(style=Finish.Clear).plate)
            assertNull(Preset.Volt.applyTo(chosen).plate)
            val photo=original.copy(look=chosen.copy(wall="sky-a.jpg"))
            val bytes=ByteArrayOutputStream()
            photo.encode(DataOutputStream(bytes))
            val stream=DataInputStream(bytes.toByteArray().inputStream())
            assertEquals(6,stream.readInt())
            val restored=Layout.decode(DataInputStream(bytes.toByteArray().inputStream()))
            assertEquals(photo,restored)
            assertEquals(preset.plate,restored.look.plate)
            val history=History()
            history.record(original)
            history.record(restored)
            assertEquals(photo,history.undo())
            assertEquals(original,history.undo())
        }
    }

    @Test fun customValuesDoNotFalselySelectPreset() {
        val base=Look()
        assertTrue(Preset.Tide.matches(base))
        assertEquals(Preset.Tide,Preset.forWall("sky-abc.jpg"))
        assertFalse(Preset.Tide.matches(base.copy(wall="sky-abc.jpg")))
        val volt=Preset.Volt.applyTo(base)
        assertFalse(Preset.Volt.matches(volt.copy(hue=209)))
        assertFalse(Preset.Volt.matches(volt.copy(opacity=0)))
        assertFalse(Preset.Volt.matches(volt.copy(style=Finish.Clear)))
        assertFalse(Preset.Orbit.matches(volt.copy(wall="orbit")))
        assertTrue(Preset.Orbit.matches(Preset.Orbit.applyTo(volt).copy(hue=209)))
    }
}
