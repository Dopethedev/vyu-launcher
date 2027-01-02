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
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val statusDispatcher = Dispatchers.IO.limitedParallelism(1)
private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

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

internal fun DeviceStatus.applyPowerIntent(
    intent: Intent,
    initial: Boolean,
    elapsedMs: Long = SystemClock.elapsedRealtime()
): DeviceStatus {
    val present = intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)
    return powerReading(
        level = if (present) intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) else -1,
        scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
        plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) > 0,
        status = if (present) intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1) else -1,
        initial = initial,
        elapsedMs = elapsedMs
    )
}

// Track initial sticky seeding so synchronous registerReceiver results populate
// immediately, duplicate sticky replays are ignored, and an immediate live
// plug-in event still fires the charging transition.
internal class PowerTracker {
    private var seeded = false

    fun apply(
        current: DeviceStatus,
        level: Int,
        scale: Int,
        plugged: Boolean,
        status: Int,
        sticky: Boolean,
        elapsedMs: Long
    ): DeviceStatus {
        if (seeded && sticky) return current
        val initial = !seeded || sticky
        seeded = true
        return current.powerReading(level, scale, plugged, status, initial, elapsedMs)
    }

    fun applyIntent(
        current: DeviceStatus,
        intent: Intent,
        sticky: Boolean,
        elapsedMs: Long = SystemClock.elapsedRealtime()
    ): DeviceStatus {
        if (intent.action != Intent.ACTION_BATTERY_CHANGED || (seeded && sticky)) return current
        val initial = !seeded || sticky
        seeded = true
        return current.applyPowerIntent(intent, initial, elapsedMs)
    }
}

private fun wifiLinkFromCapabilities(caps: NetworkCapabilities?): WifiLink = when {
    caps == null -> WifiLink.Inactive
    !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> WifiLink.Inactive
    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> WifiLink.Inactive
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> WifiLink.Connected
    else -> WifiLink.Limited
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
internal fun rememberDeviceStatus(
    observeWifi: Boolean = true,
    observePower: Boolean = true
): State<DeviceStatus> {
    val context = LocalContext.current.applicationContext
    val state = remember(context) { mutableStateOf(DeviceStatus()) }
    val scope = rememberCoroutineScope()
    LifecycleStartEffect(context, observeWifi, observePower) {
        val watch = if (observeWifi || observePower) {
            scope.launch { observeDevice(context, state, observeWifi, observePower) }
        } else null
        onStopOrDispose {
            watch?.cancel()
            // Retain the most recent glyphs during the Android transition.
            if (state.value.chargeEvent != 0L) state.value = state.value.copy(chargeEvent = 0L)
        }
    }
    return state
}

private suspend fun observeDevice(
    context: Context,
    state: MutableState<DeviceStatus>,
    observeWifi: Boolean,
    observePower: Boolean
) {
    // Both callbacks run on Main. Drop queued deliveries from a previous start.
    val watch = currentCoroutineContext().job
    val powerTracker = if (observePower) PowerTracker() else null
    val power = powerTracker?.let { tracker ->
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!watch.isActive) return
                state.value = tracker.applyIntent(
                    state.value, intent, sticky = isInitialStickyBroadcast
                )
            }
        }
    }
    var reportedWifi = false
    val wifi = if (observeWifi) object : ConnectivityManager.NetworkCallback() {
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
    } else null

    // Keep service registration and teardown off the Home transition and
    // serialize rapid start/stop cycles. Either source can fail independently
    // on a restricted device and stay unknown.
    withContext(statusDispatcher) {
        var powerRegistered = false
        var manager: ConnectivityManager? = null
        try {
            var stickyPower: Intent? = null
            if (power != null) {
                ensureActive()
                runCatching {
                    // ACTION_BATTERY_CHANGED is a framework <protected-broadcast> that
                    // only the system can send. On API 33+, RECEIVER_EXPORTED is required
                    // so BroadcastQueue delivers the system sticky broadcast instead of
                    // rejecting it with Exported Denial (uid=-1).
                    val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
                    if (Build.VERSION.SDK_INT >= 33) {
                        context.registerReceiver(power, filter, Context.RECEIVER_EXPORTED)
                    } else {
                        @Suppress("UnspecifiedRegisterReceiverFlag")
                        context.registerReceiver(power, filter)
                    }
                }.onSuccess {
                    powerRegistered = true
                    stickyPower = it
                }
            }

            var seededWifi: WifiLink? = null
            if (wifi != null) {
                ensureActive()
                val service = runCatching {
                    val cm = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
                    val request = NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .build()
                    cm.registerNetworkCallback(request, wifi, mainHandler)
                    cm
                }.getOrNull()
                manager = service
                if (service != null) {
                    ensureActive()
                    val active = runCatching { service.activeNetwork }.getOrNull()
                    seededWifi = if (active == null) {
                        WifiLink.Inactive
                    } else {
                        ensureActive()
                        runCatching { wifiLinkFromCapabilities(service.getNetworkCapabilities(active)) }
                            .getOrDefault(WifiLink.Inactive)
                    }
                }
            }

            val initialSticky = stickyPower
            val initialWifi = if (manager == null) WifiLink.Unknown else seededWifi ?: WifiLink.Inactive
            withContext(Dispatchers.Main.immediate) {
                if (powerTracker != null) {
                    if (!powerRegistered) {
                        state.value = DeviceStatus(wifi = state.value.wifi)
                    } else if (initialSticky != null) {
                        state.value = powerTracker.applyIntent(state.value, initialSticky, sticky = true)
                    }
                }
                if (wifi != null && !reportedWifi && initialWifi != state.value.wifi) {
                    state.value = state.value.copy(wifi = initialWifi)
                }
            }
            awaitCancellation()
        } finally {
            if (powerRegistered && power != null) runCatching { context.unregisterReceiver(power) }
            val activeManager = manager
            if (activeManager != null && wifi != null) {
                runCatching { activeManager.unregisterNetworkCallback(wifi) }
            }
        }
    }
}
