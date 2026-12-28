package io.github.seijikohara.femto.ui.camp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.data.camp.CampLink
import io.github.seijikohara.femto.data.camp.CampMap
import io.github.seijikohara.femto.data.camp.CampMapPlace
import io.github.seijikohara.femto.data.camp.CampMapProblem
import io.github.seijikohara.femto.data.camp.CampMapStatus
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampBatteryWarning
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceKind
import io.github.seijikohara.femto.data.devices.CampDeviceState
import io.github.seijikohara.femto.data.devices.CampFridge
import io.github.seijikohara.femto.data.devices.CampFridgeWarning
import io.github.seijikohara.femto.data.devices.CampGreyTank
import io.github.seijikohara.femto.data.devices.CampSensor
import io.github.seijikohara.femto.data.devices.CampSensorWarning
import io.github.seijikohara.femto.data.devices.CampWater
import io.github.seijikohara.femto.data.devices.FridgeReading
import io.github.seijikohara.femto.data.devices.SensorReading
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import io.github.seijikohara.femto.testfixtures.TokyoStation
import io.github.seijikohara.femto.testfixtures.fakeSavedPlace
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.goldenPath
import io.github.seijikohara.femto.ui.camp.components.NightClockFace
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CampPanelScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun mainstream() = capture("camp-panel-mainstream-1280x720") { Panel(Sample) }

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun mainstream_editing_dark() =
        capture("camp-panel-mainstream-1280x720-editing-dark", darkTheme = true) { Panel(Sample.copy(editing = true)) }

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun mainstream_linked_maps() = capture("camp-panel-mainstream-1280x720-linked-maps") { Panel(LinkedMaps) }

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun mainstream_devices() =
        capture("camp-panel-mainstream-1280x720-devices") { Panel(Sample.copy(devices = SampleDevices)) }

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun mainstream_devices_warning_dark() =
        capture("camp-panel-mainstream-1280x720-devices-warning-dark", darkTheme = true) {
            Panel(Sample.copy(devices = WarnedDevices))
        }

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun mainstream_sensors() =
        capture("camp-panel-mainstream-1280x720-sensors") { Panel(Sample.copy(devices = SensorDevices)) }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun head_unit_first_use() = capture("camp-panel-head-unit-853x512-first-use") { Panel(CampUiState()) }

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun portrait() = capture("camp-panel-portrait-412x915") { Panel(Sample) }

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun night_clock() =
        capture("camp-night-clock-mainstream-1280x720") {
            NightClockFace(is24Hour = true, onClose = {}, clock = DashboardFixtures.fixedClock)
        }

    private fun capture(
        name: String,
        darkTheme: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        rule.setContent {
            FemtoTheme(darkTheme = darkTheme) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
            }
        }
        rule.onRoot().captureRoboImage(filePath = goldenPath(name), roborazziOptions = ScreenshotCompareOptions)
    }
}

@Composable
private fun Panel(uiState: CampUiState) =
    CampPanel(
        uiState = uiState,
        // Fetched just now, so no "as of" time shows, which would change with every run.
        weather =
            fakeWeatherSnapshot().let { snapshot ->
                snapshot.copy(fetchedAt = Instant.now(), hourly = snapshot.hourly.map { it.copy(windMs = 4.2) })
            },
        here = TokyoStation,
        formats =
            CampFormats(
                is24Hour = true,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                temperatureUnit = TemperatureUnit.CELSIUS,
            ),
        links =
            CampLinks(
                onNavigate = { _, _ -> },
                onOpenUrl = {},
                onOpenPlaces = {},
                onOpenWeather = {},
                onOpenGoodmiles = {},
            ),
        onAction = {},
        onClose = {},
        modifier = Modifier.fillMaxSize(),
    )

private val Sample =
    CampUiState(
        links =
            listOf("North", "North-east", "Central and west", "South").mapIndexed { index, name ->
                CampLink(id = index + 1L, name = name, url = "https://example.com/$index")
            },
        spots =
            listOf(
                "River camp" to PlaceCategory.CAMPSITE,
                "Temple car park" to PlaceCategory.FREE_OVERNIGHT,
                "Village tap" to PlaceCategory.WATER,
                "Town dump point" to PlaceCategory.DUMP_POINT,
                "Gas shop" to PlaceCategory.COOKING_GAS,
            ).mapIndexed { index, (label, category) ->
                val target = PlaceTarget.Point(TokyoStation.latitude + 0.03 * (index + 1), TokyoStation.longitude)
                fakeSavedPlace(id = index + 1L, label = label, target = target).copy(category = category)
            },
        ticked = setOf("Roof closed", "Gas off"),
    )

private val AirCon =
    CampBattery(
        name = "Air con",
        state = CampDeviceState.CONNECTED,
        address = "a",
        chargePercent = 68,
        powerWatts = -606,
        voltageMillivolts = 26_344,
        temperatureC = 31.0,
        minutesLeft = 475,
    )

private val Fridge =
    CampFridge(
        name = "Fridge",
        state = CampDeviceState.CONNECTED,
        address = "f",
        reading = FridgeReading(on = true, eco = true, targetC = 4.0, currentC = 5.0, volts = 12.7),
    )

private val House = CampBattery(name = "House", state = CampDeviceState.LOST, address = "h")

private val SampleDevices =
    CampDevicesUiState(
        views = listOf(AirCon, Fridge, House),
        added =
            listOf(
                CampDevice("a", CampDeviceKind.BATTERY, "Air con"),
                CampDevice("f", CampDeviceKind.FRIDGE, "Fridge"),
                CampDevice("h", CampDeviceKind.BATTERY, "House"),
            ),
    )

private val WarnedDevices =
    SampleDevices.copy(
        views =
            listOf(
                AirCon.copy(chargePercent = 18, minutesLeft = 65, warning = CampBatteryWarning.LOW),
                Fridge.copy(
                    reading = Fridge.reading?.copy(currentC = 14.0),
                    warning = CampFridgeWarning.WARM,
                ),
            ),
    )

private val SensorDevices =
    SampleDevices.copy(
        views =
            listOf(
                AirCon,
                Fridge,
                CampSensor("Inside", CampDeviceState.CONNECTED, "i", reading = SensorReading(27.4, 61, 90)),
                CampSensor(
                    name = "Outside",
                    state = CampDeviceState.CONNECTED,
                    address = "o",
                    reading = SensorReading(3.6, 88, 85),
                    warning = CampSensorWarning.COLD,
                ),
                CampWater("Fresh water", CampDeviceState.CONNECTED, "w", litres = 14.0, percent = 35),
                CampGreyTank("Grey tank", CampDeviceState.CONNECTED, "g", full = true, hasWarning = true),
            ),
    )

private fun mapLink(
    id: Long,
    name: String,
    mapId: String,
) = CampLink(id, name, "https://www.google.com/maps/d/viewer?mid=$mapId")

private val LinkedMaps =
    Sample.copy(
        links =
            listOf(
                mapLink(id = 1, name = "", mapId = "van-camps-map"),
                mapLink(id = 2, name = "Free parking", mapId = "free-parking-map"),
                mapLink(id = 3, name = "Old map", mapId = "private-map"),
                CampLink(id = 4, name = "", url = "https://example.com/list"),
            ),
        maps =
            mapOf(
                "van-camps-map" to
                    CampMapStatus(CampMap("Van camps", samplePlaces("Lakeside", "Pine hill", "Waterfall"), 0)),
                "free-parking-map" to
                    CampMapStatus(CampMap("Parking", samplePlaces("Rest area", "Market square"), 0)),
                "private-map" to CampMapStatus(problem = CampMapProblem.NOT_PUBLIC),
            ),
        spots = Sample.spots.take(3),
    )

private fun samplePlaces(vararg names: String): List<CampMapPlace> =
    names.mapIndexed { index, name ->
        CampMapPlace(name, TokyoStation.latitude, TokyoStation.longitude + 0.05 * (index + 1) + 0.001 * name.length)
    }
