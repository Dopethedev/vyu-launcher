package dev.vyu.launcher

import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
class MainActivity: ComponentActivity() {
    private val model by viewModels<Model>()
    private var homeSequence by mutableIntStateOf(0)
    private var fromHome by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        fromHome=intent.isHomeEntry()
        retireOtherTasks()
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced=false
        setContent {
            val family=remember {
                FontFamily(listOf(FontWeight.Normal,FontWeight.Medium,FontWeight.SemiBold,FontWeight.Bold).map {
                    Font(R.font.inter,it,variationSettings=FontVariation.Settings(FontVariation.weight(it.weight)))
                })
            }
            MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xffb4ebff))) {
                ProvideTextStyle(TextStyle(fontFamily=family,color=Color.White,fontSize=Design.body)) {
                    model.layout?.let { Home(model,it,homeSequence,fromHome) }
                }
            }
        }
    }
    private var preferredMotionRate=0f
    private val releaseRate=Runnable { requestRate(0f) }

    private fun requestRate(hz:Float) {
        val attrs=window.attributes
        if(attrs.preferredRefreshRate!=hz) {
            attrs.preferredRefreshRate=hz
            window.attributes=attrs
        }
    }
    override fun dispatchTouchEvent(event:MotionEvent):Boolean {
        // Only vote during direct manipulation and the following spring.
        // The OS keeps control of power limits and actual display timing.
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                window.decorView.removeCallbacks(releaseRate)
                if(preferredMotionRate>0f && window.attributes.preferredRefreshRate==0f &&
                    needsMotionVote(window.decorView.display?.refreshRate ?: 0f,preferredMotionRate))
                    requestRate(preferredMotionRate)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                if(window.attributes.preferredRefreshRate>0f) window.decorView.postDelayed(releaseRate,850)
        }
        return super.dispatchTouchEvent(event)
    }
    override fun onPause() {
        window.decorView.removeCallbacks(releaseRate)
        requestRate(0f)
        super.onPause()
    }

    @Suppress("DEPRECATION")
    override fun onResume() {
        super.onResume()
        val display=windowManager.defaultDisplay
        val mode=display.mode
        preferredMotionRate=motionRate(mode.physicalWidth,mode.physicalHeight,display.supportedModes.map {
            Triple(it.physicalWidth,it.physicalHeight,it.refreshRate)
        })
        if (model.layout!=null) model.resumed()
    }
    private fun retireOtherTasks() {
        val home = isDefaultHome()
        val retireHome = when {
            fromHome && home -> false
            !fromHome && !home -> true
            else -> return
        }
        // Android separates standard preview tasks from its special Home stack.
        // Retire only an older preview after a role handoff, or a stale Home task
        // when returning to preview after another launcher takes the Home role.
        val manager = getSystemService(android.app.ActivityManager::class.java) ?: return
        manager.appTasks.forEach { task ->
            runCatching {
                val info = task.taskInfo ?: return@runCatching
                @Suppress("DEPRECATION")
                val id = if (Build.VERSION.SDK_INT >= 29) info.taskId else info.id
                if (id != taskId && info.baseIntent.component == componentName &&
                    info.baseIntent.hasCategory(Intent.CATEGORY_HOME) == retireHome) {
                    task.finishAndRemoveTask()
                }
            }
        }
    }

    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        if (intent.isHomeEntry()) {
            setIntent(intent)
            fromHome=true
            homeSequence++
            retireOtherTasks()
        } else if (!isDefaultHome()) {
            setIntent(intent)
            fromHome=false
            retireOtherTasks()
        }
    }
}
