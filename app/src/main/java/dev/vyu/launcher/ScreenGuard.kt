package dev.vyu.launcher

import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

// A photo may occupy multiple layers during a theme transition. Count them
// separately, and release after a clean frame reaches the display.
internal class ScreenGuard(private val window: Window) {
    private var users = 0
    private var generation = 0
    fun acquire() {
        generation++
        if (users++ == 0) window.addFlags(FLAG_SECURE)
    }
    fun release() {
        if (users <= 0) return
        if (--users != 0) return
        val ticket=++generation
        val view=window.decorView
        view.postOnAnimation {
            view.postOnAnimation {
                if (generation==ticket && users==0 && view.isAttachedToWindow)
                    window.clearFlags(FLAG_SECURE)
            }
        }
    }
}

@Composable
internal fun ProtectWindow(guard: ScreenGuard, needed: Boolean) {
    if (needed) DisposableEffect(guard) {
        guard.acquire()
        onDispose { guard.release() }
    }
}
