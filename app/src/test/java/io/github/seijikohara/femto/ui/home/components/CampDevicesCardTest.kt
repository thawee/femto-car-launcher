package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampBatteryWarning
import io.github.seijikohara.femto.data.devices.CampDeviceState
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.data.devices.CampFridge
import io.github.seijikohara.femto.data.devices.CampGreyTank
import io.github.seijikohara.femto.data.devices.CampSensor
import io.github.seijikohara.femto.data.devices.CampSensorWarning
import io.github.seijikohara.femto.data.devices.CampWater
import io.github.seijikohara.femto.data.devices.CampWaterWarning
import io.github.seijikohara.femto.data.devices.FridgeReading
import io.github.seijikohara.femto.data.devices.SensorReading
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/** What the dashboard says of each camping device, and that a tap opens Camp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class CampDevicesCardTest {
    @get:Rule
    val rule = createComposeRule()

    private var opened = 0

    private fun battery(
        name: String,
        watts: Int,
        warning: CampBatteryWarning? = null,
    ) = CampBattery(name, CampDeviceState.CONNECTED, chargePercent = 68, powerWatts = watts, warning = warning)

    private fun setCard(vararg devices: CampDeviceView) =
        rule.setContent {
            FemtoTheme {
                CampDevicesCard(
                    devices = devices.toList(),
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    onOpen = { opened++ },
                    hazeState = HazeState(),
                    glassConfig = GlassConfig(),
                )
            }
        }

    private fun assertShows(text: String) =
        rule.onNodeWithText(text, substring = true, useUnmergedTree = true).assertIsDisplayed()

    @Test
    fun `batteries say whether they charge or are in use, and a tap opens Camp`() {
        setCard(battery("House", watts = 240), battery("Air con", watts = -606))
        assertShows("+240 W")
        assertShows("\u2212606 W")
        rule.onNodeWithText("House", substring = true).performClickAndSettle(rule)
        assertEquals(1, opened)
    }

    @Test
    fun `a fridge that is off and a lost battery say so`() {
        val off = FridgeReading(on = false, eco = false, targetC = 4.0, currentC = 15.0, volts = 12.9)
        setCard(
            CampFridge("Fridge", CampDeviceState.CONNECTED, reading = off),
            CampBattery("House", CampDeviceState.LOST),
        )
        assertShows("15")
        assertShows(stringRes(R.string.camp_fridge_off))
        assertShows(stringRes(R.string.camp_battery_lost))
    }

    @Test
    fun `a fifth device with a warning takes the place of one without`() {
        setCard(
            battery("A", 0),
            battery("B", 0),
            battery("C", 0),
            battery("D", 0),
            battery("E", -9, CampBatteryWarning.LOW),
        )
        assertShows("E")
        assertShows(stringRes(R.string.camp_battery_low))
        rule.onNodeWithText("D", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun sensor(
        name: String,
        celsius: Double,
        warning: CampSensorWarning? = null,
    ) = CampSensor(name, CampDeviceState.CONNECTED, reading = SensorReading(celsius, 45), warning = warning)

    @Test
    fun `sensors share a line below the other devices`() {
        setCard(
            battery("A", 0),
            sensor("Inside", 27.0),
            sensor("Outside", 19.0),
            battery("B", 0),
            battery("C", 0),
            battery("D", 0),
        )
        rule
            .onNode(hasText("27", substring = true) and hasText("19", substring = true), useUnmergedTree = true)
            .assertIsDisplayed()
        assertShows("C")
        rule.onNodeWithText("D", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `a sensor with a warning keeps a line of its own`() {
        setCard(sensor("Inside", 41.0, CampSensorWarning.HOT), sensor("Outside", 33.0))
        assertShows(stringRes(R.string.camp_sensor_hot))
        assertShows(stringRes(R.string.camp_sensor_humidity, "45%"))
    }

    private fun water(warning: CampWaterWarning? = null) =
        CampWater("Water", CampDeviceState.CONNECTED, litres = 14.0, percent = 35, warning = warning)

    private fun grey(full: Boolean) = CampGreyTank("Grey", CampDeviceState.CONNECTED, full = full, hasWarning = full)

    @Test
    fun `fresh water shares the sensors' line, and a grey tank with room left waits`() {
        setCard(grey(full = false), battery("A", 0), battery("B", 0), battery("C", 0), sensor("Inside", 27.0), water())
        rule
            .onNode(hasText("27", substring = true) and hasText("35%", substring = true), useUnmergedTree = true)
            .assertIsDisplayed()
        assertShows("A")
        assertShows("B")
        assertShows("C")
        rule.onNodeWithText("Grey", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `a grey tank that is nearly full comes first`() {
        setCard(battery("A", 0), battery("B", 0), battery("C", 0), sensor("Inside", 27.0), water(), grey(full = true))
        assertShows(stringRes(R.string.camp_tank_full))
        rule.onNodeWithText("C", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `tanks alone say what they hold`() {
        setCard(water(CampWaterWarning.LOW), grey(full = false))
        assertShows(stringRes(R.string.camp_tank_low))
        assertShows("35%")
        assertShows(stringRes(R.string.camp_tank_not_full))
    }
}
