package dev.vyu.launcher

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Exercise a real English-language emulator inventory without changing its default launcher. */
class LauncherTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val device=UiDevice.getInstance(instrumentation)
    private val context=instrumentation.targetContext
    private fun homePackage()=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        .resolveActivity(context.packageManager)?.packageName
    private fun waitFor(selector:BySelector):UiObject2 {
        // The editing animation can keep the accessibility event queue busy.
        // Request a fresh tree when the system still reports the previous panel.
        val found = device.wait(Until.findObject(selector),3000)
        if (found != null) return found
        if (android.os.Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        return requireNotNull(device.wait(Until.findObject(selector),7000)) { "Missing $selector" }
    }
    private fun text(value:Int)=By.text(context.getString(value))
    private fun pause() { Thread.sleep(550) }

    // Read behind the same queue as the launcher's atomic writes.
    private fun saved() = kotlinx.coroutines.runBlocking(storageDispatcher) {
        requireNotNull(HomeStore(context.filesDir).restore())
    }

    @Before fun preview() {
        // Editing deliberately animates. Bound UiAutomator idle waits and synchronize on visible elements.
        Configurator.getInstance().waitForIdleTimeout=1000
        val previous=homePackage()
        context.startActivity(Intent(Intent.ACTION_MAIN).setClass(context,MainActivity::class.java)
            .addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        waitFor(text(R.string.search))
        pause()
        assertEquals(previous,homePackage())
    }

    @Test fun searchClearAndDismiss() {
        waitFor(text(R.string.search)).click()
        val input=waitFor(By.clazz("android.widget.EditText"))
        input.text="__no_match_vyu_794__"
        waitFor(text(R.string.no_results))
        waitFor(By.desc(context.getString(R.string.clear))).click()
        assertTrue(device.wait(Until.gone(text(R.string.no_results)),3000))
        waitFor(text(R.string.cancel)).click()
        waitFor(text(R.string.search))
    }

    @Test fun idleSearchStaysHiddenUntilTapped() {
        val field=By.pkg(context.packageName).clazz("android.widget.EditText")
        // Allow the optional idle preparation to run before the first tap.
        Thread.sleep(2300)
        assertFalse(device.hasObject(field))
        assertFalse(device.hasObject(text(R.string.cancel)))
        waitFor(text(R.string.search)).click()
        val input=waitFor(field)
        assertEquals(1,device.findObjects(field).size)
        input.text="__vyu_immediate_search_84193__"
        waitFor(text(R.string.no_results))
        waitFor(text(R.string.cancel)).click()
        assertTrue(device.wait(Until.gone(field),4000))
        waitFor(text(R.string.search))
        pause()
        waitFor(text(R.string.search)).click()
        assertTrue(waitFor(field).text.orEmpty().isEmpty())
        waitFor(text(R.string.cancel)).click()
        assertTrue(device.wait(Until.gone(field),4000))
    }

    @Test fun libraryCategoryHidesUnderlyingControls() {
        val width=device.displayWidth
        val y=device.displayHeight*6/10
        device.swipe(width*9/10,y,width/10,y,20)
        waitFor(text(R.string.library))
        pause()
        val other=By.pkg(context.packageName).desc(context.getString(R.string.other))
        // The stock emulator images group at least five apps under Other.
        // Smaller inventories have no overflow tile to open.
        org.junit.Assume.assumeTrue("No visible Other overflow",device.hasObject(other))
        waitFor(other).click()
        waitFor(text(R.string.done))
        assertTrue(device.wait(Until.gone(text(R.string.library)),3000))
        assertFalse(device.hasObject(By.desc(context.getString(R.string.settings))))
        waitFor(text(R.string.done)).click()
        waitFor(text(R.string.library))
    }

    @Test fun libraryAndBack() {
        val width=device.displayWidth
        val y=device.displayHeight*6/10
        device.swipe(width*9/10,y,width/10,y,18)
        pause() // Wait for the target cell to reach its final screen coordinates.
        waitFor(text(R.string.library)).click()
        waitFor(By.clazz("android.widget.EditText"))
        waitFor(text(R.string.cancel)).click()
        waitFor(text(R.string.library))
        pause()
        device.waitForIdle(2200)
        // The pager keeps the library composed and the dots visible while returning.
        // A second Back during that transition could leave preview.
        device.pressBack()
        // Older system keyboards may still own Back as their window closes.
        // Wait beyond the entire pager settle before checking the current surface.
        if (!device.wait(Until.hasObject(text(R.string.search)),2500) &&
            device.hasObject(text(R.string.library))) {
            device.pressBack()
        }
        waitFor(text(R.string.search))
    }

    // The theme collection and controls share a scrollable area below
    // the fixed Preview header. Swipe within it, away from the system edges.
    private fun scrollCustomize(toTop:Boolean) {
        val x=device.displayWidth/2
        val upper=device.displayHeight*48/100
        val lower=device.displayHeight*84/100
        if(toTop) device.swipe(x,upper,x,lower,28) else device.swipe(x,lower,x,upper,28)
        pause()
    }

    @Test fun editModeSwipeReturnsToToolbar() {
        val original=saved()
        val right=device.displayWidth*85/100
        val left=device.displayWidth*15/100
        val y=device.displayHeight*7/10
        // Swipe from the same empty spot used for the long press. A swipe
        // starting on an occupied cell in edit mode would move that shortcut.
        assertTrue(device.swipe(right,y,right,y,190))
        waitFor(text(R.string.customize))
        assertTrue(device.swipe(right,y,left,y,22))
        waitFor(text(R.string.library))
        pause()
        assertTrue(device.swipe(left,y,right,y,22))
        waitFor(text(R.string.customize))
        pause()
        waitFor(text(R.string.done)).click()
        waitFor(text(R.string.search))
        assertEquals(original,saved())
    }

    @Test fun rapidThemeChangesAndScrollingDiscardDraft() {
        val original=saved()
        val x=device.displayWidth/2
        val y=device.displayHeight*7/10
        assertTrue(device.swipe(x,y,x,y,190))
        waitFor(text(R.string.customize)).click()
        waitFor(text(R.string.themes))
        pause()
        waitFor(text(R.string.moods)).click()
        waitFor(text(R.string.glacier))
        pause()
        // Resolve all positions before the burst so the accessibility tree
        // never waits for a previous animation to finish between taps.
        val cards=listOf(Preset.Glacier,Preset.Bloom,Preset.Dusk)
        val centers=cards.associateWith { waitFor(text(it.label)).visibleCenter }
        val last=cards.first { it.opacity!=original.look.opacity }
        for(preset in cards + last) {
            val point=centers.getValue(preset)
            assertTrue(device.click(point.x,point.y))
        }
        fun expectOpacity(value:Int) {
            scrollCustomize(false)
            waitFor(By.text(context.getString(R.string.amount,value)))
        }
        expectOpacity(last.opacity)
        scrollCustomize(true)
        waitFor(text(last.label))
        waitFor(text(R.string.cancel)).click()
        pause()
        waitFor(text(R.string.customize)).click()
        waitFor(text(R.string.themes))
        pause()
        expectOpacity(original.look.opacity)
        device.pressBack()
        waitFor(text(R.string.customize))
        pause()
        device.pressBack()
        waitFor(text(R.string.search))
        assertEquals(original,saved())
    }

    @Test fun customizeCancels() {
        device.click(device.displayWidth/2,device.displayHeight*7/10)
        val y=device.displayHeight*7/10
        device.swipe(device.displayWidth/2,y,device.displayWidth/2,y,156)
        waitFor(text(R.string.customize)).click()
        waitFor(text(R.string.tinted)).click()
        pause()
        scrollCustomize(false)
        waitFor(By.desc(context.getString(R.string.hue)))
        waitFor(text(R.string.cancel)).click()
        pause()
        waitFor(text(R.string.done)).click()
        waitFor(text(R.string.search))
    }

    @Test fun cancelledGlassChangeRestoresPriorOpacity() {
        fun open() {
            val y=device.displayHeight*7/10
            device.swipe(device.displayWidth/2,y,device.displayWidth/2,y,160)
            waitFor(text(R.string.customize)).click()
            waitFor(text(R.string.themes))
            pause()
            scrollCustomize(false)
            waitFor(text(R.string.opacity))
        }
        open()
        val percent=By.text(java.util.regex.Pattern.compile("[0-9]{1,3}%"))
        val old=waitFor(percent).text
        val slider=waitFor(By.desc(context.getString(R.string.opacity))).visibleBounds
        val x=if(old=="75%") slider.left+slider.width()/4 else slider.left+slider.width()*3/4
        device.click(x,slider.centerY())
        pause()
        assertNotEquals(old,waitFor(percent).text)
        waitFor(text(R.string.cancel)).click()
        pause()
        // A cancelled preview returns to edit mode. Reopen the same panel there.
        waitFor(text(R.string.customize)).click()
        waitFor(text(R.string.themes))
        pause()
        scrollCustomize(false)
        waitFor(text(R.string.opacity))
        assertEquals(old,waitFor(percent).text)
        waitFor(text(R.string.cancel)).click()
        pause()
        device.pressBack()
        waitFor(text(R.string.search))
    }

    @Test fun pullDownAndReopenClearsOldQuery() {
        val x=device.displayWidth/2
        device.swipe(x,device.displayHeight*5/10,x,device.displayHeight*8/10,20)
        waitFor(By.clazz("android.widget.EditText")).text="unmatched_724881"
        waitFor(text(R.string.no_results))
        waitFor(text(R.string.cancel)).click()
        pause()
        waitFor(text(R.string.search)).click()
        waitFor(By.clazz("android.widget.EditText"))
        assertFalse(device.hasObject(text(R.string.no_results)))
        waitFor(text(R.string.cancel)).click()
        pause()
        waitFor(text(R.string.search))
    }

    @Test fun retainedSearchDoesNotInterceptPaging() {
        val w=device.displayWidth
        val y=device.displayHeight*6/10
        waitFor(text(R.string.search)).click()
        waitFor(By.clazz("android.widget.EditText"))
        waitFor(text(R.string.cancel)).click()
        pause()
        repeat(2) {
            assertFalse(device.hasObject(By.clazz("android.widget.EditText")))
            device.swipe(w*9/10,y,w/10,y,20)
            waitFor(text(R.string.library))
            pause()
            device.swipe(w/10,y,w*9/10,y,20)
            pause()
            waitFor(text(R.string.search))
        }
        waitFor(text(R.string.search)).click()
        waitFor(By.clazz("android.widget.EditText"))
        waitFor(text(R.string.cancel)).click()
    }

    @Test fun swipeStartingOnAnIconDoesNotLaunchIt() {
        val w=device.displayWidth
        val y=device.displayHeight/11
        // First grid row, safely inside the system's gesture edges.
        device.swipe(w*85/100,y,w*15/100,y,22)
        waitFor(text(R.string.library))
        pause()
        assertEquals(context.packageName,device.currentPackageName)
        device.swipe(w*15/100,y,w*85/100,y,22)
        waitFor(text(R.string.search))
        pause()
        assertEquals(context.packageName,device.currentPackageName)
        assertFalse(device.hasObject(text(R.string.customize)))
    }

    @Test fun libraryAndHomeKeepOnlyOneActiveSearchField() {
        val field=By.clazz("android.widget.EditText")
        val width=device.displayWidth
        val y=device.displayHeight*6/10
        fun enterAndCancel() {
            val input=waitFor(field)
            assertEquals(1,device.findObjects(field).size)
            assertFalse(device.hasObject(text(R.string.no_results)))
            input.text="vyu_no_match_7319"
            waitFor(text(R.string.no_results))
            waitFor(text(R.string.cancel)).click()
            assertTrue(device.wait(Until.gone(field),4000))
            pause()
        }
        waitFor(text(R.string.search)).click()
        enterAndCancel()
        device.swipe(width*9/10,y,width/10,y,20)
        pause()
        waitFor(text(R.string.library)).click()
        enterAndCancel()
        waitFor(text(R.string.library))
        device.swipe(width/10,y,width*9/10,y,20)
        pause()
        waitFor(text(R.string.search)).click()
        enterAndCancel()
        waitFor(text(R.string.search))
    }

    @Test fun statusControlsAndChargingPreferenceSurviveReopening() {
        val status=By.desc(context.getString(R.string.settings))
        val done=By.desc(context.getString(R.string.done))
        fun fromShortcut() {
            // Home cells, including folders, expose their label even with large icons.
            val cell=By.pkg(context.packageName).desc(java.util.regex.Pattern.compile(".+"))
            val point=waitFor(cell).visibleCenter
            assertTrue(device.swipe(point.x,point.y,point.x,point.y,190))
            waitFor(text(R.string.edit))
            pause()
            waitFor(text(R.string.settings)).click()
            waitFor(done)
            pause()
        }
        fun toggle(id:Int) {
            val row=By.textContains(context.getString(id))
            val x=device.displayWidth/2
            val height=device.displayHeight
            for (attempt in 1..3) {
                if(device.hasObject(row)) break
                device.swipe(x,height*65/100,x,height*42/100,24)
                pause()
            }
            waitFor(row).click()
            pause()
        }
        val original=saved()
        if(!original.look.showStatus) {
            fromShortcut()
            toggle(R.string.show_status)
            preview()
        }
        waitFor(status).click()
        waitFor(text(R.string.settings))
        waitFor(By.textContains(context.getString(R.string.wifi)))
        waitFor(By.textContains(context.getString(R.string.battery)))
        // Verify the initial system reading even when no new power event occurs.
        val reading=context.registerReceiver(null,android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (reading != null && reading.getBooleanExtra(android.os.BatteryManager.EXTRA_PRESENT,true)) {
            val level=reading.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL,-1)
            val scale=reading.getIntExtra(android.os.BatteryManager.EXTRA_SCALE,-1)
            if (scale > 0 && level in 0..scale) {
                val percent=((level*100L+scale/2)/scale).toInt()
                waitFor(By.textContains(context.getString(R.string.amount,percent)))
            }
        }
        device.pressBack()
        waitFor(text(R.string.search))
        pause()
        waitFor(status).click()
        waitFor(done)
        pause()
        toggle(R.string.show_status)
        toggle(R.string.charging_animation)
        waitFor(done).click()
        // A changed layout can briefly replace Search with Undo.
        waitFor(text(R.string.search))
        assertFalse(device.hasObject(status))
        preview()
        assertFalse(device.hasObject(status))
        val changed=original.look.copy(showStatus=false,chargeAnimation=!original.look.chargeAnimation)
        assertEquals(original.copy(look=changed),saved())

        fromShortcut()
        if(original.look.showStatus) toggle(R.string.show_status)
        toggle(R.string.charging_animation)
        waitFor(done).click()
        preview()
        assertEquals(original,saved())
        assertEquals(original.look.showStatus,device.hasObject(status))
    }

    @Test fun searchIsClearedWhenPreviewLosesFocus() {
        val field=By.clazz("android.widget.EditText")
        waitFor(text(R.string.search)).click()
        waitFor(field).text="__vyu_private_query__"
        waitFor(text(R.string.no_results))
        // Pause and resume the same task without clearing its activity.
        context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue(device.wait(Until.gone(By.pkg(context.packageName)),5000))
        device.pressBack()
        waitFor(text(R.string.search))
        pause()
        assertFalse(device.hasObject(field))
        waitFor(text(R.string.search)).click()
        assertTrue(waitFor(field).text.orEmpty().isEmpty())
        assertFalse(device.hasObject(text(R.string.no_results)))
    }

    @Test fun privacySearchAndEditControls() {
        val original=saved()
        val status=By.desc(context.getString(R.string.settings))
        val prompt=text(R.string.type_to_find)
        val field=By.clazz("android.widget.EditText")
        fun applyControls(target: Look) {
            val current=saved().look
            if (current.showStatus) waitFor(status).click()
            else {
                val first=By.pkg(context.packageName).desc(java.util.regex.Pattern.compile(".+"))
                val center=waitFor(first).visibleCenter
                assertTrue(device.swipe(center.x,center.y,center.x,center.y,190))
                waitFor(text(R.string.edit))
                pause()
                waitFor(text(R.string.settings)).click()
            }
            waitFor(text(R.string.privacy_controls)).click()
            waitFor(text(R.string.hide_before_typing))
            pause()
            if(current.hideBeforeTyping!=target.hideBeforeTyping) {
                waitFor(text(R.string.hide_before_typing)).click()
                pause()
            }
            if(current.dragOnlyEditing!=target.dragOnlyEditing) {
                waitFor(text(R.string.drag_only_editing)).click()
                pause()
            }
            waitFor(By.desc(context.getString(R.string.done))).click()
            waitFor(text(R.string.search))
            pause()
            assertEquals(original.copy(look=target),saved())
        }

        try {
            applyControls(original.look.copy(hideBeforeTyping=true,dragOnlyEditing=!original.look.dragOnlyEditing))
            preview()
            waitFor(text(R.string.search)).click()
            waitFor(prompt)
            for(action in listOf(R.string.add,R.string.more))
                assertFalse(device.hasObject(By.desc(context.getString(action))))
            // Both English emulator images provide the stock Settings app.
            waitFor(field).text="sett"
            waitFor(By.pkg(context.packageName).text("Settings"))
            assertFalse(device.hasObject(prompt))
            waitFor(By.desc(context.getString(R.string.clear))).click()
            waitFor(prompt)
            assertFalse(device.hasObject(By.pkg(context.packageName).text("Settings")))
        } finally {
            // Recreate the preview to dismiss the keyboard even if an assertion failed.
            preview()
            applyControls(original.look)
        }
    }

    @Test fun organizeCancelApplyAndRestoreAfterReopening() {
        fun open() {
            val x=device.displayWidth/2
            val y=device.displayHeight*7/10
            // Search can reappear before the edit toolbar has left the input tree.
            // Wait for the resting surface before starting another long press.
            waitFor(text(R.string.search))
            device.waitForIdle(1800)
            pause()
            assertTrue(device.swipe(x,y,x,y,190))
            pause()
            waitFor(text(R.string.organize)).click()
            waitFor(text(R.string.cancel))
            pause()
        }
        Configurator.getInstance().waitForIdleTimeout=250
        val previous=homePackage()
        val original=saved()
        open()
        waitFor(text(R.string.cancel)).click()
        pause()
        waitFor(text(R.string.done)).click()
        waitFor(text(R.string.search))
        assertEquals(original,saved())

        open()
        waitFor(text(R.string.apply_arrangement)).click()
        waitFor(text(R.string.undo))
        // Recreate the preview, discarding in-memory Undo history.
        preview()
        val grouped=saved()
        open()
        waitFor(text(R.string.restore_arrangement)).click()
        waitFor(text(R.string.search))
        assertEquals(original,saved())
        assertEquals(previous,homePackage())

        assertEquals(original.look,grouped.look)
        assertEquals(original.slots.take(DOCK),grouped.slots.take(DOCK))
        fun shortcuts(layout:Layout) = layout.slots.filterNotNull().flatMap {
            if (it.folder) it.children else listOf(it.id)
        }.sorted()
        assertEquals(shortcuts(original),shortcuts(grouped))
        assertTrue(grouped.slots.count { it != null } < original.slots.count { it != null })
    }

    @Test fun previewThemesAndUndo() {
        fun edit() {
            val y=device.displayHeight*7/10
            device.swipe(device.displayWidth/2,y,device.displayWidth/2,y,158)
            waitFor(text(R.string.customize)).click()
            waitFor(text(R.string.themes))
            pause()
        }
        fun amount():String {
            waitFor(text(R.string.themes))
            scrollCustomize(false)
            val selector=By.text(java.util.regex.Pattern.compile("[0-9]{1,3}%"))
            val value=waitFor(selector).text
            scrollCustomize(true)
            waitFor(text(R.string.classics)).click()
            pause()
            return value
        }
        edit()
        val before=amount()
        // Make the test independent of any preset already saved by the owner.
        val first=if(before=="22%") R.string.dawn else R.string.orbit
        val percent=if(first==R.string.dawn) "38%" else "22%"
        waitFor(text(first)).click()
        pause()
        assertEquals(percent,amount())
        waitFor(text(R.string.wall_only)).click()
        waitFor(text(R.string.volt)).click()
        pause()
        assertEquals(percent,amount())
        waitFor(text(R.string.cancel)).click()
        pause()
        waitFor(text(R.string.customize)).click()
        waitFor(text(R.string.themes))
        pause()
        assertEquals(before,amount())
        waitFor(text(first)).click()
        pause()
        waitFor(text(R.string.done)).click()
        pause()
        waitFor(text(R.string.undo)).click()
        pause()
        waitFor(text(R.string.customize)).click()
        waitFor(text(R.string.themes))
        pause()
        assertEquals(before,amount())
        device.pressBack()
        pause()
        waitFor(text(R.string.done)).click()
        waitFor(text(R.string.search))
    }

    @Test fun studioPreviewAndWallpaperOnlyPreserveInk() {
        val original=saved()
        val x=device.displayWidth/2
        val y=device.displayHeight*7/10
        device.swipe(x,y,x,y,176)
        waitFor(text(R.string.customize)).click()
        waitFor(text(R.string.studio)).click()
        for(id in listOf(R.string.himal,R.string.echo,R.string.apex,R.string.koi)) {
            waitFor(text(id)).click()
        }
        pause()
        waitFor(text(R.string.preview_theme)).click()
        waitFor(By.desc(context.getString(R.string.back_to_themes)))
        device.pressBack()
        waitFor(text(R.string.koi))
        assertEquals(original,saved())
        waitFor(text(R.string.wall_only)).click()
        waitFor(text(R.string.himal)).click()
        pause()
        waitFor(text(R.string.done)).click()
        waitFor(text(R.string.undo))
        pause()
        assertEquals(original.copy(look=Preset.Koi.applyTo(original.look).copy(wall="himal")),saved())
        waitFor(text(R.string.undo)).click()
        pause()
        assertEquals(original,saved())
        device.pressBack()
        waitFor(text(R.string.search))
    }

    @Test fun inspectThemeAndReturnWithoutLaunchingOrSaving() {
        val original=saved()
        val x=device.displayWidth/2
        val y=device.displayHeight*7/10
        device.swipe(x,y,x,y,170)
        waitFor(text(R.string.customize)).click()
        waitFor(text(R.string.heroes)).click()
        for(id in listOf(R.string.spider_man,R.string.iron_man,R.string.batman)) {
            waitFor(text(id)).click()
        }
        pause()
        val overlay=By.desc(context.getString(R.string.back_to_themes))
        waitFor(text(R.string.preview_theme)).click()
        waitFor(overlay)
        pause()
        assertFalse(device.hasObject(text(R.string.done)))
        // A tap directly over a Home icon should return to the same sheet.
        device.click(device.displayWidth/8,device.displayHeight/10)
        waitFor(text(R.string.batman))
        // The original sheet returns from below the display. Its child text
        // appears in the accessibility tree while tab bounds are still moving.
        pause()
        assertEquals(context.packageName,device.currentPackageName)
        waitFor(text(R.string.moods)).click()
        for(id in listOf(R.string.glacier,R.string.bloom,R.string.dusk)) {
            waitFor(text(id)).click()
        }
        pause()
        waitFor(text(R.string.preview_theme)).click()
        waitFor(overlay)
        device.pressBack()
        waitFor(text(R.string.dusk))
        pause()
        assertEquals(original,saved())
        waitFor(text(R.string.done)).click()
        waitFor(text(R.string.undo))
        pause()
        assertEquals(original.copy(look=Preset.Dusk.applyTo(original.look)),saved())
        waitFor(text(R.string.undo)).click()
        pause()
        assertEquals(original,saved())
        device.pressBack()
        waitFor(text(R.string.search))
    }
}
