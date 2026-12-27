package dev.vyu.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class WifiLink { Unknown, Inactive, Connected, Limited }

@Immutable
internal data class DeviceStatus(
    val percent: Int? = null,
    val charging: Boolean = false,
    val plugged: Boolean = false,
    val wifi: WifiLink = WifiLink.Unknown,
    val chargeEvent: Long = 0L
)

internal fun DeviceStatus.powerReading(
    level: Int, scale: Int, plugged: Boolean, status: Int, initial: Boolean, elapsedMs: Long
): DeviceStatus {
    val percent = if (scale > 0 && level in 0..scale) ((100L * level + scale / 2) / scale).toInt() else null
    val active = plugged && status == BatteryManager.BATTERY_STATUS_CHARGING
    return copy(percent = percent, plugged = plugged, charging = active, chargeEvent = when {
        initial || !active -> 0L
        !charging -> elapsedMs
        else -> chargeEvent
    })
}

// During a handover, Android can report the new link before retiring the old one.
internal class WifiConnections<T> {
    private val links = mutableMapOf<T, Boolean>()

    fun update(key: T, validated: Boolean?): WifiLink {
        if (validated == null) links.remove(key) else links[key] = validated
        return when {
            links.isEmpty() -> WifiLink.Inactive
            links.containsValue(true) -> WifiLink.Connected
            else -> WifiLink.Limited
        }
    }
}

@Composable
internal fun rememberDeviceStatus(): State<DeviceStatus> {
    val context = LocalContext.current.applicationContext
    val state = remember(context) { mutableStateOf(DeviceStatus()) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(context) {
        val watch = scope.launch { observeDevice(context, state) }
        onPauseOrDispose {
            watch.cancel()
            // Retain the most recent glyphs during the Android transition.
            state.value = state.value.copy(chargeEvent = 0L)
        }
    }
    return state
}

private suspend fun observeDevice(context: Context, state: MutableState<DeviceStatus>) {
    // Both callbacks run on Main. Drop queued deliveries from a previous resume.
    val watch = currentCoroutineContext().job
    val power = object : BroadcastReceiver() {
        private var first = true
        override fun onReceive(context: Context, intent: Intent) {
            if (!watch.isActive || intent.action != Intent.ACTION_BATTERY_CHANGED) return
            val present = intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)
            state.value = state.value.powerReading(
                level = if (present) intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) else -1,
                scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
                plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) > 0,
                status = if (present) intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1) else -1,
                initial = first || isInitialStickyBroadcast,
                elapsedMs = SystemClock.elapsedRealtime()
            )
            first = false
        }
    }
    var reportedWifi = false
    val wifi = object : ConnectivityManager.NetworkCallback() {
        private val links = WifiConnections<Network>()
        private fun update(network: Network, validated: Boolean?) {
            if (!watch.isActive) return
            reportedWifi = true
            val link = links.update(network, validated)
            if (link != state.value.wifi) state.value = state.value.copy(wifi = link)
        }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
            update(network, caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))

        override fun onLost(network: Network) = update(network, null)
    }

    // Keep service registration and teardown off the Home transition. Either
    // source can fail independently on a restricted device and stay unknown.
    withContext(Dispatchers.IO) {
        val registered = runCatching {
            // This single protected action can only be sent by Android.
            // Android 8 replays the initial value with uid -1, so applying
            // the AndroidX sender permission discards that first sample.
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(power, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(power, filter)
            }
        }.isSuccess
        val manager = runCatching {
            val service = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            service.registerNetworkCallback(request, wifi, Handler(Looper.getMainLooper()))
            service
        }.getOrNull()
        try {
            // Android does not deliver a callback when no matching network
            // exists. Give initial capabilities a chance to arrive before
            // showing Disconnected. No polling or work between events.
            if (manager != null) delay(180)
            withContext(Dispatchers.Main.immediate) {
                if (!registered) state.value = DeviceStatus(wifi = state.value.wifi)
                if (!reportedWifi) state.value = state.value.copy(
                    wifi = if (manager == null) WifiLink.Unknown else WifiLink.Inactive
                )
            }
            awaitCancellation()
        } finally {
            if (registered) runCatching { context.unregisterReceiver(power) }
            if (manager != null) runCatching { manager.unregisterNetworkCallback(wifi) }
        }
    }
}
