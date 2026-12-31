package io.github.seijikohara.femto.data.devices

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val MINUTE = 60_000L

class DeviceTrackTest {
    private val battery = CampDevice("a", CampDeviceKind.BATTERY, "Air con")
    private val fridge = CampDevice("f", CampDeviceKind.FRIDGE, "Fridge")
    private val sensor = CampDevice("s", CampDeviceKind.SENSOR, "Inside", warnHot = true, warnCold = true)

    private val water = CampDevice("w", CampDeviceKind.WATER, "Fresh water", litres = 40)
    private val grey = CampDevice("g", CampDeviceKind.GREY_TANK, "Grey tank")

    private fun status(
        percent: Int = 80,
        currentMa: Int = 0,
        hotC: Double = 25.0,
        fault: CampBatteryWarning? = null,
    ) = JkStatus(
        cellsMv = List(8) { 3_300 },
        voltageMv = 26_400,
        currentMa = currentMa,
        chargePercent = percent,
        remainingMah = percent * 1_000L,
        fullMah = 100_000,
        cycles = 1,
        temperaturesC = listOf(hotC),
        fault = fault,
    )

    private fun reading(
        currentC: Double,
        volts: Double = 12.8,
        on: Boolean = true,
    ) = FridgeReading(on = on, eco = false, targetC = 4.0, currentC = currentC, volts = volts)

    // One reply a minute, from minute 0.
    private fun after(
        device: CampDevice,
        replies: List<DeviceReply>,
    ): CampDeviceView =
        replies
            .foldIndexed(DeviceTrack()) { minute, track, reply ->
                track.received(reply, minute * MINUTE).watched(device, minute * MINUTE)
            }.view(device, paused = false, nowMs = (replies.size - 1) * MINUTE)

    private fun warnings(
        device: CampDevice,
        vararg replies: DeviceReply,
    ): Any? =
        when (val view = after(device, replies.toList())) {
            is CampBattery -> view.warning
            is CampFridge -> view.warning
            is CampSensor -> view.warning
            is CampWater -> view.warning
            is CampGreyTank -> view.hasWarning
        }

    private fun fridgeAfter(
        minutes: Int,
        reading: FridgeReading,
        device: CampDevice = fridge,
    ) = warnings(device, *Array(minutes + 1) { reading })

    @Test
    fun `low charge warns once it stays and clears with some margin`() {
        assertNull(warnings(battery, status(19)))
        assertEquals(CampBatteryWarning.LOW, warnings(battery, status(19), status(19)))
        assertEquals(CampBatteryWarning.LOW, warnings(battery, status(19), status(19), status(22)))
        assertNull(warnings(battery, status(19), status(19), status(23)))
        assertNull(warnings(battery.copy(warn = false), status(5), status(5)))
    }

    @Test
    fun `heat warns above fifty degrees and a fault at once`() {
        assertEquals(CampBatteryWarning.HOT, warnings(battery, status(hotC = 52.0), status(hotC = 52.0)))
        assertNull(warnings(battery, status(hotC = 50.0), status(hotC = 50.0)))
        assertEquals(
            CampBatteryWarning.OVERLOAD,
            warnings(battery, status(fault = CampBatteryWarning.OVERLOAD)),
        )
    }

    @Test
    fun `the time left follows the average and stops at twenty percent`() {
        val view = assertIs<CampBattery>(after(battery, List(3) { status(percent = 60, currentMa = -10_000) }))
        assertEquals(240, view.minutesLeft)
        assertEquals(24, view.nominalVolts)
        assertEquals(-10_000, view.currentMa)
        assertNull(view.minutesToFull)
    }

    @Test
    fun `a charger starts the average again`() {
        val used = List(5) { status(percent = 60, currentMa = -10_000) }
        val charged = List(3) { status(percent = 60, currentMa = 20_000) }
        assertEquals(120, assertIs<CampBattery>(after(battery, used + charged)).minutesToFull)
    }

    @Test
    fun `a warm fridge warns after half an hour without cooling`() {
        assertNull(fridgeAfter(29, reading(14.0)))
        assertEquals(CampFridgeWarning.WARM, fridgeAfter(30, reading(14.0)))
        assertNull(fridgeAfter(60, reading(9.0)))
        assertNull(fridgeAfter(60, reading(25.0, on = false)))
    }

    @Test
    fun `a fridge still cooling down does not warn`() =
        assertNull(warnings(fridge, *Array(100) { reading(30.0 - it / 20) }))

    @Test
    fun `a warm warning stays until the fridge is cold again`() {
        val warm = Array(31) { reading(14.0) }
        assertEquals(CampFridgeWarning.WARM, warnings(fridge, *warm, reading(10.0)))
        assertNull(warnings(fridge, *warm, reading(9.0)))
    }

    @Test
    fun `low supply warns after a minute on twelve and on twenty-four volts`() {
        assertNull(fridgeAfter(0, reading(4.0, volts = 11.9)))
        assertEquals(CampFridgeWarning.LOW_SUPPLY, fridgeAfter(1, reading(4.0, volts = 11.9)))
        assertNull(fridgeAfter(5, reading(4.0, volts = 12.0)))
        assertEquals(CampFridgeWarning.LOW_SUPPLY, fridgeAfter(1, reading(4.0, volts = 23.9)))
        assertNull(fridgeAfter(5, reading(4.0, volts = 24.0)))
        assertNull(fridgeAfter(5, reading(4.0, volts = 11.0), fridge.copy(warnSupply = false)))
    }

    @Test
    fun `old readings are not shown`() {
        val track = DeviceTrack().received(reading(4.0), nowMs = 0)
        assertEquals(CampDeviceState.CONNECTING, DeviceTrack().view(fridge, false, 0).state)
        assertEquals(CampDeviceState.CONNECTED, track.view(fridge, false, FRESH_MS).state)
        val old = assertIs<CampFridge>(track.failed(DeviceProblem.UNREACHABLE).view(fridge, false, FRESH_MS + 1))
        assertEquals(CampDeviceState.LOST, old.state)
        assertEquals(DeviceProblem.UNREACHABLE, old.problem)
        assertNull(old.reading)
        assertEquals(CampDeviceState.PAUSED, track.view(fridge, true, 0).state)
    }

    @Test
    fun `a sensor warns at its limits only, and only when asked to`() {
        fun warningAt(
            celsius: Double,
            device: CampDevice = sensor,
        ) = warnings(device, SensorReading(celsius), SensorReading(celsius))
        assertEquals(CampSensorWarning.HOT, warningAt(35.5))
        assertNull(warningAt(35.0))
        assertNull(warningAt(5.0))
        assertEquals(CampSensorWarning.COLD, warningAt(4.5))
        assertNull(warningAt(60.0, sensor.copy(warnHot = false)))
        assertNull(warningAt(-9.0, sensor.copy(warnCold = false)))
    }

    @Test
    fun `a sensor's reading outlasts broadcasts that went by unheard, but not for ever`() {
        val track = DeviceTrack().received(SensorReading(27.0), nowMs = 0)
        assertEquals(CampDeviceState.CONNECTED, track.view(sensor, paused = false, nowMs = SENSOR_FRESH_MS).state)
        assertEquals(CampDeviceState.LOST, track.view(sensor, paused = false, nowMs = SENSOR_FRESH_MS + 1).state)
    }

    @Test
    fun `fresh water shows its share of the tank and warns when low`() {
        val view = assertIs<CampWater>(after(water, listOf(WaterReading(14.0))))
        assertEquals(35, view.percent)
        assertEquals(14.0, view.litres)
        assertNull(view.warning)
        val low = WaterReading(4.0)
        assertEquals(CampWaterWarning.LOW, warnings(water, low, low))
        assertNull(warnings(water.copy(warn = false), low, low))
    }

    @Test
    fun `more water than the tank holds is a full tank`() {
        assertEquals(100, assertIs<CampWater>(after(water, listOf(WaterReading(55.0)))).percent)
    }

    @Test
    fun `tank sensors that contradict each other warn even with the low warning off`() {
        val confused = WaterReading(4.0, problem = true)
        assertEquals(CampWaterWarning.PROBLEM, warnings(water.copy(warn = false), confused))
    }

    @Test
    fun `a grey tank warns once it is nearly full, unless told not to`() {
        assertEquals(true, warnings(grey, GreyTankReading(full = true)))
        assertEquals(false, warnings(grey, GreyTankReading(full = false)))
        assertEquals(false, warnings(grey.copy(warn = false), GreyTankReading(full = true)))
    }

    private val metered = CampDevice("m", CampDeviceKind.METERED_BATTERY, "Fridge battery", ampHours = 120)

    @Test
    fun `stale house meter keeps only its identity`() {
        val track = DeviceTrack().received(BatteryReading(80, voltageMv = 12900, powerWatts = -78.0), 0)
        val stale = assertIs<CampBattery>(track.view(metered, paused = false, nowMs = FRESH_MS + 1))
        assertEquals(CampDeviceState.LOST, stale.state)
        assertEquals(12, stale.nominalVolts)
        assertNull(stale.currentMa)
        assertNull(stale.chargePercent)
    }

    @Test
    fun `a metered battery shows its charge and the time left at the present use`() {
        val inUse = BatteryReading(chargePercent = 60, voltageMv = 13_000, powerWatts = -78.0)
        val view = assertIs<CampBattery>(after(metered, List(3) { inUse }))
        assertEquals(60, view.chargePercent)
        assertEquals(-78, view.powerWatts)
        // 72 Ah less the reserve of 24, at 6 A.
        assertEquals(480, view.minutesLeft)
        assertEquals(12, view.nominalVolts)
        assertNull(view.warning)
        assertEquals(
            CampBatteryWarning.LOW,
            warnings(metered, inUse.copy(chargePercent = 15), inUse.copy(chargePercent = 15)),
        )
    }

    @Test
    fun `a metered battery has no charge before its first full one`() {
        val view =
            assertIs<CampBattery>(
                after(metered, List(3) { BatteryReading(null, voltageMv = 12_900, powerWatts = -78.0) }),
            )
        assertNull(view.chargePercent)
        assertNull(view.minutesLeft)
        assertNull(view.warning)
        assertEquals(12_900, view.voltageMillivolts)
    }
}
