package io.github.seijikohara.femto.ui.camp

import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampDeviceState
import io.github.seijikohara.femto.data.devices.CampFridge
import io.github.seijikohara.femto.data.devices.CampGreyTank
import io.github.seijikohara.femto.data.devices.CampSensor
import io.github.seijikohara.femto.data.devices.CampWater
import io.github.seijikohara.femto.data.devices.CampWaterWarning
import io.github.seijikohara.femto.data.devices.FridgeReading
import io.github.seijikohara.femto.data.devices.SensorReading
import io.github.seijikohara.femto.ui.camp.components.toRemoteDevice
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import org.junit.Test
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CampRemoteDeviceTest {
    private val now = LocalTime.NOON

    @Test
    fun `metered battery preserves its protocol kind for handoff`() {
        val battery = CampBattery("Battery", CampDeviceState.CONNECTED, voltageMillivolts = 12_800)
        assertEquals("BATTERY", battery.toRemoteDevice(TemperatureUnit.CELSIUS, null, now).kind)
        assertEquals(
            "METERED_BATTERY",
            battery.copy(metered = true).toRemoteDevice(TemperatureUnit.CELSIUS, null, now).kind,
        )
    }

    @Test
    fun `connected devices need an actual reading to be fresh`() {
        val devices = listOf(
            CampBattery("Battery", CampDeviceState.CONNECTED),
            CampFridge("Fridge", CampDeviceState.CONNECTED),
            CampSensor("Sensor", CampDeviceState.CONNECTED),
            CampWater("Water", CampDeviceState.CONNECTED),
            CampGreyTank("Grey", CampDeviceState.CONNECTED),
        )
        devices.forEach { device ->
            val remote = device.toRemoteDevice(TemperatureUnit.CELSIUS, null, now)
            assertFalse(remote.fresh == true, device.name)
            assertNull(remote.detail, device.name)
        }
    }

    @Test
    fun `current readings are fresh for each device kind`() {
        val devices = listOf(
            CampBattery("Battery", CampDeviceState.CONNECTED, voltageMillivolts = 12_800),
            CampFridge("Fridge", CampDeviceState.CONNECTED, reading = FridgeReading(true, true, 4.0, 5.0, 12.8)),
            CampSensor("Sensor", CampDeviceState.CONNECTED, reading = SensorReading(25.0)),
            CampWater("Water", CampDeviceState.CONNECTED, litres = 20.0),
            CampGreyTank("Grey", CampDeviceState.CONNECTED, full = false),
        )
        devices.forEach { device ->
            assertTrue(device.toRemoteDevice(TemperatureUnit.CELSIUS, null, now).fresh == true, device.name)
        }
    }

    @Test
    fun `unknown grey tank never says OK`() {
        val remote = CampGreyTank("Grey", CampDeviceState.LOST)
            .toRemoteDevice(TemperatureUnit.CELSIUS, null, now)
        assertEquals(false, remote.fresh)
        assertNull(remote.detail)
        assertNull(remote.headline)
    }

    @Test
    fun `stale grey reading cannot be reported as OK`() {
        val remote = CampGreyTank("Grey", CampDeviceState.PAUSED, full = false)
            .toRemoteDevice(TemperatureUnit.CELSIUS, null, now)
        assertEquals(false, remote.fresh)
        assertNull(remote.detail)
    }

    @Test
    fun `fresh grey tank shows its known state in the headline`() {
        val tank = CampGreyTank("Grey", CampDeviceState.CONNECTED, full = false)
        assertEquals("OK", tank.toRemoteDevice(TemperatureUnit.CELSIUS, null, now).headline)
        assertEquals("Nearly full", tank.copy(full = true).toRemoteDevice(TemperatureUnit.CELSIUS, null, now).headline)
    }

    @Test
    fun `water sensor fault keeps alert but excludes remaining litres`() {
        val remote = CampWater("Water", CampDeviceState.CONNECTED, litres = 10.0, warning = CampWaterWarning.PROBLEM)
            .toRemoteDevice(TemperatureUnit.CELSIUS, null, now)
        assertEquals(true, remote.fresh)
        assertEquals("Water tank alert", remote.warning)
        assertNull(remote.litresLeft)
    }

    @Test
    fun `visible surface determines Cabin mode`() {
        assertEquals("DRIVE", cabinMode(campVisible = false, nightClock = false))
        assertEquals("DRIVE", cabinMode(campVisible = false, nightClock = true))
        assertEquals("CAMP", cabinMode(campVisible = true, nightClock = false))
        assertEquals("SLEEP", cabinMode(campVisible = true, nightClock = true))
    }

    @Test
    fun `fresh water exports remaining litres while stale water exports no value`() {
        val water = CampWater("Water", CampDeviceState.CONNECTED, litres = 18.5, percent = 46)
        assertEquals(18.5, water.toRemoteDevice(TemperatureUnit.CELSIUS, null, now).litresLeft)
        val stale = water
            .copy(state = CampDeviceState.LOST)
            .toRemoteDevice(TemperatureUnit.CELSIUS, null, now)
        assertEquals(false, stale.fresh)
        assertNull(stale.headline)
        assertNull(stale.detail)
        assertNull(stale.litresLeft)
    }
}
