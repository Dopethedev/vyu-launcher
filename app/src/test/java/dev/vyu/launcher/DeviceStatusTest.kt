package dev.vyu.launcher

import android.os.BatteryManager.BATTERY_STATUS_CHARGING
import android.os.BatteryManager.BATTERY_STATUS_DISCHARGING
import android.os.BatteryManager.BATTERY_STATUS_FULL
import android.os.BatteryManager.BATTERY_STATUS_NOT_CHARGING
import org.junit.Assert.*
import org.junit.Test

class DeviceStatusTest {
    @Test fun scaledBatteryLevelsRoundWithoutOverflowOrInventingUnknownLevels() {
        fun read(level: Int, scale: Int) = DeviceStatus().powerReading(
            level, scale, false, BATTERY_STATUS_DISCHARGING, initial = true, elapsedMs = 100
        ).percent
        assertEquals(0, read(0, 100))
        assertEquals(38, read(3, 8))
        assertEquals(100, read(Int.MAX_VALUE, Int.MAX_VALUE))
        assertNull(read(0, 0))
        assertNull(read(-1, 100))
        assertNull(read(145, 100))
    }

    @Test fun chargingAtResumeOrAnotherStickyBroadcastNeverTriggersAnimation() {
        val initial = DeviceStatus().powerReading(12, 100, true, BATTERY_STATUS_CHARGING, true, 1)
        assertTrue(initial.charging)
        assertEquals(0L, initial.chargeEvent)
        val later = initial.powerReading(13, 100, true, BATTERY_STATUS_CHARGING, false, 2)
        assertEquals(0L, later.chargeEvent)
        val off = later.powerReading(13, 100, false, BATTERY_STATUS_DISCHARGING, false, 3)
        assertEquals(0L, off.powerReading(14, 100, true, BATTERY_STATUS_CHARGING, true, 4).chargeEvent)
    }

    @Test fun onlyRealChargingEdgesTriggerEventsAndPreserveWifi() {
        val initial = DeviceStatus(wifi = WifiLink.Limited)
            .powerReading(73, 100, false, BATTERY_STATUS_DISCHARGING, true, 5)
        val plugged = initial.powerReading(73, 100, true, BATTERY_STATUS_NOT_CHARGING, false, 6)
        assertTrue(plugged.plugged)
        assertFalse(plugged.charging)
        assertEquals(0L, plugged.chargeEvent)
        val active = plugged.powerReading(73, 100, true, BATTERY_STATUS_CHARGING, false, 7)
        val tick = active.powerReading(74, 100, true, BATTERY_STATUS_CHARGING, false, 8)
        assertEquals(7L, active.chargeEvent)
        assertEquals(7L, tick.chargeEvent)
        assertEquals(WifiLink.Limited, tick.wifi)
        val full = tick.powerReading(100, 100, true, BATTERY_STATUS_FULL, false, 9)
        assertFalse(full.charging)
        assertTrue(full.plugged)
        assertEquals(0L, full.chargeEvent)
        val removed = tick.powerReading(74, 100, false, BATTERY_STATUS_CHARGING, false, 10)
        assertFalse(removed.charging)
        assertEquals(0L, removed.chargeEvent)
        assertEquals(11L, removed.powerReading(74, 100, true, BATTERY_STATUS_CHARGING, false, 11).chargeEvent)
    }

    @Test fun wifiValidationAndHandoverRememberTheRemainingLink() {
        val links = WifiConnections<Int>()
        assertEquals(WifiLink.Limited, links.update(1, false))
        assertEquals(WifiLink.Connected, links.update(1, true))
        assertEquals(WifiLink.Connected, links.update(2, false))
        assertEquals(WifiLink.Connected, links.update(2, true))
        assertEquals(WifiLink.Connected, links.update(1, null))
        assertEquals(WifiLink.Limited, links.update(2, false))
        assertEquals(WifiLink.Inactive, links.update(2, null))
    }

    @Test fun stickyInitialReadingFollowedByLivePlugInFiresChargeEvent() {
        val tracker = PowerTracker()
        val seeded = tracker.apply(
            current = DeviceStatus(wifi = WifiLink.Connected),
            level = 64,
            scale = 100,
            plugged = false,
            status = BATTERY_STATUS_DISCHARGING,
            sticky = true,
            elapsedMs = 100L
        )
        assertEquals(64, seeded.percent)
        assertFalse(seeded.charging)
        assertFalse(seeded.plugged)
        assertEquals(0L, seeded.chargeEvent)
        assertEquals(WifiLink.Connected, seeded.wifi)

        val replayed = tracker.apply(
            current = seeded,
            level = 64,
            scale = 100,
            plugged = false,
            status = BATTERY_STATUS_DISCHARGING,
            sticky = true,
            elapsedMs = 120L
        )
        assertSame(seeded, replayed)

        val pluggedIn = tracker.apply(
            current = replayed,
            level = 64,
            scale = 100,
            plugged = true,
            status = BATTERY_STATUS_CHARGING,
            sticky = false,
            elapsedMs = 250L
        )
        assertTrue(pluggedIn.charging)
        assertTrue(pluggedIn.plugged)
        assertNotEquals(0L, pluggedIn.chargeEvent)
        assertEquals(250L, pluggedIn.chargeEvent)

        val lateSticky = tracker.apply(
            current = pluggedIn,
            level = 64,
            scale = 100,
            plugged = false,
            status = BATTERY_STATUS_DISCHARGING,
            sticky = true,
            elapsedMs = 260L
        )
        assertSame(pluggedIn, lateSticky)
    }

    @Test fun stickyInitialChargingDoesNotTriggerAnimation() {
        val tracker = PowerTracker()
        val seeded = tracker.apply(
            current = DeviceStatus(),
            level = 50,
            scale = 100,
            plugged = true,
            status = BATTERY_STATUS_CHARGING,
            sticky = true,
            elapsedMs = 100L
        )
        assertTrue(seeded.charging)
        assertEquals(0L, seeded.chargeEvent)
        val tick = tracker.apply(
            current = seeded,
            level = 51,
            scale = 100,
            plugged = true,
            status = BATTERY_STATUS_CHARGING,
            sticky = false,
            elapsedMs = 200L
        )
        assertEquals(51, tick.percent)
        assertEquals(0L, tick.chargeEvent)
    }
}
