package dev.vyu.launcher

import android.content.Intent
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.layout.SubcomposeLayoutState
import androidx.compose.ui.unit.Constraints
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Same portrait emulator and empty long-press area as LauncherTest. */
class EditorRegressionTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context=instrumentation.targetContext
    private val device=UiDevice.getInstance(instrumentation)
    private lateinit var activity:MainActivity
    private lateinit var model:Model

    private fun visible(id:Int)=requireNotNull(device.wait(
        Until.findObject(By.text(context.getString(id))),7000
    )) { "Missing ${context.getString(id)}" }

    @Before fun startPreview() {
        Configurator.getInstance().waitForIdleTimeout=1000
        activity=instrumentation.startActivitySync(Intent(Intent.ACTION_MAIN)
            .setClass(context,MainActivity::class.java)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as MainActivity
        visible(R.string.search)
        instrumentation.runOnMainSync { model=ViewModelProvider(activity)[Model::class.java] }
    }

    private fun enterEdit() {
        val x=device.displayWidth/2
        val y=device.displayHeight*7/10
        assertTrue(device.swipe(x,y,x,y,175))
        visible(R.string.customize)
    }

    @Test fun interruptedPremeasurementResumesOnceOrYieldsToVisibleSheet() {
        // Exercise the exact frame boundary without relying on the relative
        // speed of a real gesture and Compose's cooperative work slices.
        val bounds=Constraints.fixed(1080,2200)
        var measures=0
        val slot=object:SubcomposeLayoutState.PrecomposedSlotHandle {
            override val placeablesCount=1
            override fun premeasure(index:Int,constraints:Constraints) {
                assertEquals(0,index)
                assertEquals(bounds,constraints)
                measures++
            }
            override fun dispose()=fail("The layout owns this slot")
        }
        val interrupted=CustomizeWarmup()
        interrupted.pending=slot
        interrupted.premeasureIfIdle(false,bounds)
        assertFalse(interrupted.finished)
        assertSame(slot,interrupted.pending)
        assertEquals(0,measures)
        interrupted.premeasureIfIdle(true,bounds)
        interrupted.premeasureIfIdle(true,bounds)
        assertTrue(interrupted.finished)
        assertNull(interrupted.pending)
        assertEquals(1,measures)

        val opened=CustomizeWarmup()
        opened.pending=slot
        opened.finish()
        opened.premeasureIfIdle(true,bounds)
        assertNull(opened.pending)
        assertEquals(1,measures)
    }

    @Test fun swipeDuringEarlyEditLeavesCustomizeUsableAndLayoutUnchanged() {
        val original=requireNotNull(model.layout)
        val right=device.displayWidth*85/100
        val left=device.displayWidth*15/100
        val y=device.displayHeight*7/10
        Configurator.getInstance().waitForIdleTimeout=0
        try {
            // No tree lookup or idle wait between the hold and the swipe.
            assertTrue(device.swipe(right,y,right,y,119))
            assertTrue(device.swipe(right,y,left,y,22))
            visible(R.string.library)
            Thread.sleep(450)
            assertTrue(device.swipe(left,y,right,y,22))
            visible(R.string.customize)
            Thread.sleep(550)
            assertFalse(device.hasObject(By.text(context.getString(R.string.preview_theme))))
            visible(R.string.customize).click()
            visible(R.string.preview_theme)
            device.pressBack()
            visible(R.string.customize)
            device.pressBack()
            visible(R.string.search)
            assertEquals(original,model.layout)
        } finally { Configurator.getInstance().waitForIdleTimeout=1000 }
    }

    @Test fun immediateCustomizeAndReopenKeepsHiddenSheetOutOfHome() {
        val original=requireNotNull(model.layout)
        val x=device.displayWidth/2
        val y=device.displayHeight*7/10
        Configurator.getInstance().waitForIdleTimeout=0
        try {
            assertTrue(device.swipe(x,y,x,y,119))
            visible(R.string.customize).click()
            visible(R.string.preview_theme)
            Thread.sleep(350)
            visible(R.string.cancel).click()
            visible(R.string.customize)
            Thread.sleep(750)
            assertFalse(device.hasObject(By.text(context.getString(R.string.preview_theme))))
            visible(R.string.customize).click()
            visible(R.string.preview_theme)
            Thread.sleep(350)
            device.pressBack()
            visible(R.string.customize)
            Thread.sleep(350)
            device.pressBack()
            visible(R.string.search)
            assertEquals(original,model.layout)
        } finally { Configurator.getInstance().waitForIdleTimeout=1000 }
    }

    @Test fun undoAfterWarmupOpensTheRestoredCollection() {
        val original=requireNotNull(model.layout)
        val group=Preset.entries.firstOrNull { it.wall==original.look.wall }?.group ?: ThemeGroup.Studio
        val other=if(group==ThemeGroup.Studio) Preset.Orbit else Preset.Echo
        instrumentation.runOnMainSync { model.save(original.copy(look=other.applyTo(original.look))) }
        try {
            enterEdit()
            // Let the slot finish precomposition and premeasurement before Undo.
            Thread.sleep(2000)
            assertFalse(device.hasObject(By.text(context.getString(R.string.preview_theme))))
        } finally {
            instrumentation.runOnMainSync { model.undo() }
        }
        assertEquals(original,model.layout)
        visible(R.string.customize).click()
        visible(Preset.entries.first { it.group==group }.label)
        visible(R.string.cancel).click()
        visible(R.string.customize)
        device.pressBack()
        visible(R.string.search)
        assertEquals(original,model.layout)
    }

    @Test fun folderExitReleasesHomeForTheNextTap() {
        val original=requireNotNull(model.layout)
        val dock=original.slots.take(DOCK).filterNotNull().filter { it.id in model.catalog.byId }
        val folderName="Vyu regression fixture"
        val grouped=original.move(dock[1].id,original.find(dock[0].id),true,folderName)
        instrumentation.runOnMainSync { model.save(grouped,false) }
        try {
            val folder=By.pkg(context.packageName).desc(folderName)
            val title=By.pkg(context.packageName).desc(context.getString(R.string.rename))
            repeat(2) {
                requireNotNull(device.wait(Until.findObject(folder),4000)).click()
                requireNotNull(device.wait(Until.findObject(title),4000))
                Thread.sleep(420)
                device.pressBack()
                assertTrue(device.wait(Until.gone(title),4000))
                visible(R.string.search)
                Thread.sleep(450)
                assertEquals(grouped,model.layout)
            }
        } finally {
            instrumentation.runOnMainSync { model.save(original,false) }
        }
    }

    @Test fun releasingRemoveAfterBackKeepsTheShortcut() {
        val original=requireNotNull(model.layout)
        val first=original.slots.take(DOCK).filterNotNull().first { it.id in model.catalog.byId }
        val label=model.catalog.byId.getValue(first.id).label
        val icon=requireNotNull(device.wait(Until.findObject(
            By.pkg(context.packageName).desc(label)),5000))
        val center=icon.visibleCenter
        assertTrue(device.swipe(center.x,center.y,center.x,center.y,180))
        visible(R.string.remove)
        Thread.sleep(500)
        val button=visible(R.string.remove).visibleCenter
        instrumentation.runOnMainSync {
            val start=SystemClock.uptimeMillis()
            fun send(action:Int,elapsed:Long) {
                val event=MotionEvent.obtain(start,start+elapsed,action,
                    button.x.toFloat(),button.y.toFloat(),0)
                event.source=InputDevice.SOURCE_TOUCHSCREEN
                try { activity.dispatchTouchEvent(event) } finally { event.recycle() }
            }
            send(MotionEvent.ACTION_DOWN,0)
            activity.onBackPressedDispatcher.onBackPressed()
            send(MotionEvent.ACTION_UP,40)
        }
        visible(R.string.search)
        assertEquals(original,model.layout)
    }

    @Test fun dockDragFollowsTheLastTargetAndGroupsOnlyAfterDwell() {
        val original=requireNotNull(model.layout)
        val dock=original.slots.take(DOCK).filterNotNull().filter { it.id in model.catalog.byId }
        fun position(tile:Tile):android.graphics.Point {
            val label=model.catalog.byId.getValue(tile.id).label
            return requireNotNull(device.wait(Until.findObject(
                By.pkg(context.packageName).desc(label)),5000)).visibleCenter
        }
        enterEdit()
        val source=position(dock[0])
        val target=position(dock[1])
        val next=position(dock[2])
        var start=0L
        fun send(action:Int,at:android.graphics.Point) {
            instrumentation.runOnMainSync {
                if(action==MotionEvent.ACTION_DOWN) start=SystemClock.uptimeMillis()
                val event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,
                    at.x.toFloat(),at.y.toFloat(),0)
                event.source=InputDevice.SOURCE_TOUCHSCREEN
                try { activity.dispatchTouchEvent(event) } finally { event.recycle() }
            }
        }
        try {
            send(MotionEvent.ACTION_DOWN,source)
            send(MotionEvent.ACTION_MOVE,target)
            Thread.sleep(250)
            send(MotionEvent.ACTION_MOVE,next)
            Thread.sleep(340)
            send(MotionEvent.ACTION_MOVE,android.graphics.Point(next.x+2,next.y))
            send(MotionEvent.ACTION_UP,next)
            visible(R.string.customize)
            assertEquals(original.move(dock[0].id,original.find(dock[2].id)),model.layout)
            // The lifted shortcut is now at the third position. Do a real
            // hover while making small adjustments within one target.
            send(MotionEvent.ACTION_DOWN,next)
            send(MotionEvent.ACTION_MOVE,target)
            repeat(6) { index ->
                Thread.sleep(130)
                send(MotionEvent.ACTION_MOVE,android.graphics.Point(target.x+index,target.y))
            }
            send(MotionEvent.ACTION_UP,target)
            visible(R.string.customize)
            val group=requireNotNull(model.layout)[original.find(dock[1].id)]
            assertEquals(listOf(dock[1].id,dock[0].id),group?.children)
        } finally {
            instrumentation.runOnMainSync { model.save(original,false) }
            device.pressBack()
        }
    }

    @Test fun backThenImmediateDragCannotMoveShortcutsThroughTheClosingSheet() {
        val original=requireNotNull(model.layout)
        enterEdit()
        visible(R.string.customize).click()
        visible(R.string.preview_theme)
        Thread.sleep(500)
        // Dispatch in the same main-loop turn so the exit cannot finish
        // before the pointer lands, even with system animations off.
        instrumentation.runOnMainSync {
            activity.onBackPressedDispatcher.onBackPressed()
            val start=SystemClock.uptimeMillis()
            val root=activity.window.decorView
            fun send(action:Int,x:Float,elapsed:Long) {
                val event=MotionEvent.obtain(start,start+elapsed,action,x*root.width,root.height*.09f,0)
                event.source=InputDevice.SOURCE_TOUCHSCREEN
                try { activity.dispatchTouchEvent(event) } finally { event.recycle() }
            }
            send(MotionEvent.ACTION_DOWN,.19f,0)
            send(MotionEvent.ACTION_MOVE,.27f,10)
            send(MotionEvent.ACTION_MOVE,.40f,20)
            send(MotionEvent.ACTION_UP,.40f,30)
        }
        visible(R.string.customize)
        assertEquals(original,model.layout)
        device.pressBack()
        visible(R.string.search)
    }
}
