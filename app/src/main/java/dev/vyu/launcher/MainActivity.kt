package dev.vyu.launcher

import android.content.Intent
import android.os.Build
import android.os.Bundle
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
    override fun onResume() {
        super.onResume()
        // On API 30+, DisplayModeDirector boosts adaptive 90/120 Hz on touch
        // without mutating window.attributes (which triggers relayoutWindow).
        if (Build.VERSION.SDK_INT < 30) {
            @Suppress("DEPRECATION")
            val display=windowManager.defaultDisplay
            val mode=display.mode
            val rate=motionRate(mode.physicalWidth,mode.physicalHeight,display.supportedModes.map {
                Triple(it.physicalWidth,it.physicalHeight,it.refreshRate)
            })
            if (rate>0f) {
                val attrs=window.attributes
                if (attrs.preferredRefreshRate!=rate) {
                    attrs.preferredRefreshRate=rate
                    window.attributes=attrs
                }
            }
        }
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
