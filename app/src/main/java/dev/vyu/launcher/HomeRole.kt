package dev.vyu.launcher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

// A public entry point can receive arbitrary intents. Only the system's default
// selection authorizes the preview-to-Home handoff.
internal fun Intent.isHomeEntry() = action == Intent.ACTION_MAIN && data == null &&
    type == null && hasCategory(Intent.CATEGORY_HOME) && !hasCategory(Intent.CATEGORY_LAUNCHER)

internal fun Context.isDefaultHome(): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= 29) {
        getSystemService(RoleManager::class.java)?.let {
            if (it.isRoleAvailable(RoleManager.ROLE_HOME))
                return it.isRoleHeld(RoleManager.ROLE_HOME)
        }
    }
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName == packageName
}.getOrDefault(false)

internal fun Context.homeRequest(): Intent {
    if (Build.VERSION.SDK_INT >= 29) runCatching {
        getSystemService(RoleManager::class.java)?.let {
            if (it.isRoleAvailable(RoleManager.ROLE_HOME))
                return it.createRequestRoleIntent(RoleManager.ROLE_HOME)
        }
    }
    return Intent(Settings.ACTION_HOME_SETTINGS)
}
