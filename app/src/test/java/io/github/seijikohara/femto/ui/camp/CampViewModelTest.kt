package io.github.seijikohara.femto.ui.camp

import io.github.seijikohara.femto.data.camp.CampBackup
import io.github.seijikohara.femto.data.camp.CampBackupSpot
import io.github.seijikohara.femto.data.camp.CampLevelZero
import io.github.seijikohara.femto.data.camp.CampLink
import io.github.seijikohara.femto.data.camp.CampMap
import io.github.seijikohara.femto.data.camp.CampMapPlace
import io.github.seijikohara.femto.data.camp.CampMapStatus
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceKind
import io.github.seijikohara.femto.data.devices.CampDeviceState
import io.github.seijikohara.femto.data.devices.CampFridge
import io.github.seijikohara.femto.data.devices.CampSensor
import io.github.seijikohara.femto.data.devices.DeviceProblem
import io.github.seijikohara.femto.data.devices.NearbyDevice
import io.github.seijikohara.femto.data.devices.SensorReading
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.testfixtures.FakeCampDevices
import io.github.seijikohara.femto.testfixtures.FakeCampMapSource
import io.github.seijikohara.femto.testfixtures.FakeCampStore
import io.github.seijikohara.femto.testfixtures.FakeSavedPlacesStore
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.TokyoStation
import io.github.seijikohara.femto.testfixtures.fakeSavedPlace
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.ui.camp.components.adjustedTilt
import io.github.seijikohara.femto.ui.camp.components.nightClockReadingsOrNull
import io.github.seijikohara.femto.ui.camp.components.sunriseChargeOrNull
import io.github.seijikohara.femto.ui.camp.components.tiltDegrees
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.degreesLabel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val MAP_ID = "1jyj0dAarOk0NwmbD5wc"
private const val MAP_LINK = "https://www.google.com/maps/d/viewer?mid=$MAP_ID"

private val Drift = PlaceTarget.Point(TokyoStation.latitude + 0.0005, TokyoStation.longitude)
private val NextCamp = PlaceTarget.Point(TokyoStation.latitude + 0.01, TokyoStation.longitude)

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CampViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private val store = FakeCampStore()
    private val maps = FakeCampMapSource()
    private val devices = FakeCampDevices()
    private val goodmiles = MutableStateFlow(emptyList<CampBattery>())

    private fun TestScope.subscribed(places: FakeSavedPlacesStore = FakeSavedPlacesStore()): CampViewModel =
        CampViewModel(store, places, maps, devices, goodmiles).also { viewModel ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        }

    @Test
    fun `ticks stay while the van stays and go at the next camp`() =
        runTest {
            val viewModel = subscribed()
            viewModel.onAction(CampAction.Tick("Gas off", TokyoStation))

            viewModel.onAction(CampAction.Opened(Drift))
            assertEquals(setOf("Gas off"), viewModel.uiState.value.ticked)

            viewModel.onAction(CampAction.Opened(null))
            assertEquals(setOf("Gas off"), viewModel.uiState.value.ticked)

            viewModel.onAction(CampAction.Opened(NextCamp))
            assertEquals(emptySet(), viewModel.uiState.value.ticked)
        }

    @Test
    fun `ticks survive a ViewModel restart at the same camp`() =
        runTest {
            val first = subscribed()
            first.onAction(CampAction.Tick("Gas off", TokyoStation))

            val restarted = subscribed()
            restarted.onAction(CampAction.Opened(Drift))
            assertEquals(setOf("Gas off"), restarted.uiState.value.ticked)
        }

    @Test
    fun `night clock formats connected device headlines and skips silent ones`() {
        val battery = CampBattery("24V", CampDeviceState.CONNECTED, chargePercent = 92)
        val sensor = CampSensor("Inside", CampDeviceState.CONNECTED, reading = SensorReading(26.2))
        val lost = CampBattery("House", CampDeviceState.LOST)

        assertEquals(
            "\u206824V\u2069 92% · \u2068Inside\u2069 ${TemperatureUnit.CELSIUS.degreesLabel(26.2)}",
            nightClockReadingsOrNull(listOf(battery, sensor, lost), TemperatureUnit.CELSIUS),
        )
        assertNull(nightClockReadingsOrNull(listOf(lost), TemperatureUnit.CELSIUS))
    }

    @Test
    fun `sunrise projection estimates charge left by morning while discharging`() {
        val battery =
            CampBattery(
                name = "24V",
                state = CampDeviceState.CONNECTED,
                chargePercent = 80,
                powerWatts = -120,
                minutesLeft = 840,
                remainingMah = 80_000,
                fullMah = 100_000,
            )
        // 8 hours (480 min) until 06:00 sunrise from 22:00: burns 480/840 of the 70% usable reserve = 40%, leaving 40%.
        assertEquals(40, sunriseChargeOrNull(battery, LocalTime.of(6, 0), LocalTime.of(22, 0)))
        // Charging produces no discharge projection.
        assertNull(sunriseChargeOrNull(battery.copy(powerWatts = 200), LocalTime.of(6, 0), LocalTime.of(22, 0)))
    }

    @Test
    fun `leveler computes pitch, roll and zero offset`() {
        val flat = tiltDegrees(0f, 0f, 9.81f)
        assertEquals(0.0, flat.first, 0.01)
        assertEquals(0.0, flat.second, 0.01)
        val adjusted = adjustedTilt(3.5 to -2.0, CampLevelZero(pitchDeg = 1.5, rollDeg = -2.0))
        assertEquals(2.0, adjusted.first, 0.01)
        assertEquals(0.0, adjusted.second, 0.01)
    }

    @Test
    fun `selecting a saved spot fetches its tonight forecast`() =
        runTest {
            val spot = fakeSavedPlace(5, "Mountain", NextCamp).copy(category = PlaceCategory.CAMPSITE)
            val expected = fakeWeatherSnapshot()
            val viewModel =
                CampViewModel(
                    store = store,
                    placesStore = FakeSavedPlacesStore(listOf(spot)),
                    maps = maps,
                    devices = devices,
                    goodmilesBatteries = goodmiles,
                    fetchWeather = { _, _ -> expected },
                ).also { vm ->
                    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
                }

            viewModel.onAction(CampAction.SelectWeatherSpot(5))
            assertEquals(5L, viewModel.uiState.value.selectedWeatherSpotId)
            assertEquals(expected, viewModel.uiState.value.spotWeather)

            viewModel.onAction(CampAction.SelectWeatherSpot(null))
            assertNull(viewModel.uiState.value.selectedWeatherSpotId)
            assertNull(viewModel.uiState.value.spotWeather)
        }

    @Test
    fun `import places deduplicates and restore backup writes camp state`() =
        runTest {
            val places = FakeSavedPlacesStore()
            val viewModel = subscribed(places)
            viewModel.onAction(
                CampAction.ImportPlaces(
                    listOf(
                        CampMapPlace("Pine camp", NextCamp.latitude, NextCamp.longitude),
                        CampMapPlace("Pine camp dup", NextCamp.latitude, NextCamp.longitude),
                    ),
                ),
            )
            assertEquals(
                listOf("Pine camp"),
                viewModel.uiState.value.spots
                    .map { it.title },
            )

            val backup =
                CampBackup(
                    links = listOf(CampLink(1, "North", "https://example.com/north")),
                    checklist = listOf("Gas off"),
                    devices = listOf(CampDevice("a", CampDeviceKind.BATTERY, "24V")),
                    levelZero = CampLevelZero(1.0, -0.5),
                    spots = listOf(CampBackupSpot("Lake", latitude = Drift.latitude, longitude = Drift.longitude)),
                )
            viewModel.onAction(CampAction.RestoreBackup(backup))
            assertEquals(backup.links, store.links.value)
            assertEquals(listOf("Gas off"), store.checklist.value)
            assertEquals(backup.devices, store.replacedDevices.value)
            assertEquals(backup.levelZero, store.levelZero.value)
            assertEquals(2, viewModel.uiState.value.spots.size)
        }

    @Test
    fun `opening the panel and changing the links look for newer maps`() =
        runTest {
            val viewModel = subscribed()
            viewModel.onAction(CampAction.Opened(TokyoStation))
            viewModel.onAction(CampAction.SaveLink(null, "", MAP_LINK))
            viewModel.onAction(CampAction.DeleteLink(1))
            assertEquals(3, maps.refreshes)
        }

    @Test
    fun `the linked maps' places come nearest first, and in the map's order without a position`() =
        runTest {
            val viewModel = subscribed()
            viewModel.onAction(CampAction.SaveLink(null, "", MAP_LINK))
            val far = CampMapPlace("Far", NextCamp.latitude, NextCamp.longitude)
            val near = CampMapPlace("Near", Drift.latitude, Drift.longitude)
            maps.maps.value = mapOf(MAP_ID to CampMapStatus(CampMap("Camps", listOf(far, near), readAtMs = 0)))

            val state = viewModel.uiState.value
            val nearest = state.nearestMapPlaces(TokyoStation, count = 5)

            assertEquals(listOf("Near" to "Camps", "Far" to "Camps"), nearest.map { it.place.name to it.mapName })
            assertEquals(listOf(far), state.nearestMapPlaces(here = null, count = 1).map { it.place })
        }

    @Test
    fun `a second tap takes the tick back`() =
        runTest {
            val viewModel = subscribed()
            repeat(2) { viewModel.onAction(CampAction.Tick("Gas off", TokyoStation)) }
            assertEquals(emptySet(), viewModel.uiState.value.ticked)
        }

    @Test
    fun `the checklist is the built-in one until the user changes it`() =
        runTest {
            val viewModel = subscribed()
            assertNull(viewModel.uiState.value.checklist)

            viewModel.onAction(CampAction.SetChecklist(listOf(" Gas off ", "", "Gas off", "Awning in")))
            assertEquals(listOf("Gas off", "Awning in"), viewModel.uiState.value.checklist)
        }

    @Test
    fun `only places of a camp type are camp spots, nearest first`() =
        runTest {
            val far = fakeSavedPlace(1, "Far", NextCamp).copy(category = PlaceCategory.WATER)
            val home = fakeSavedPlace(2, "Home", TokyoStation).copy(category = PlaceCategory.HOME)
            val text = fakeSavedPlace(3, "Text", PlaceTarget.Query("camp")).copy(category = PlaceCategory.CAMPSITE)
            val near = fakeSavedPlace(4, "Near", Drift).copy(category = PlaceCategory.TOILET)

            val spots = subscribed(FakeSavedPlacesStore(listOf(text, far, home, near))).uiState.value.spots

            val nearby = spots.nearestFirst(TokyoStation)
            assertEquals(listOf(near, far, text), nearby.map { it.place })
            assertNull(nearby.last().distanceMeters)
        }

    @Test
    fun `a picked device is identified, named and added`() =
        runTest {
            val viewModel = subscribed()
            val nearby = NearbyDevice("f", "Cool box", likely = false)
            devices.around.value = listOf(nearby)
            devices.kinds["f"] = CampDeviceKind.FRIDGE

            viewModel.onAction(CampAction.SearchDevices)
            assertEquals(
                listOf(nearby),
                viewModel.uiState.value.devices.search
                    ?.nearby,
            )

            viewModel.onAction(CampAction.PickDevice(nearby))
            val found = CampDevice("f", CampDeviceKind.FRIDGE, "Cool box")
            assertEquals(
                found,
                viewModel.uiState.value.devices.search
                    ?.identified,
            )

            viewModel.onAction(CampAction.SaveDevice(found.copy(name = "Fridge")))
            assertEquals(
                listOf("Fridge"),
                viewModel.uiState.value.devices.added
                    .map { it.name },
            )
            assertNull(viewModel.uiState.value.devices.search)

            viewModel.onAction(CampAction.SearchDevices)
            assertEquals(
                emptyList(),
                viewModel.uiState.value.devices.search
                    ?.nearby,
            )
        }

    @Test
    fun `a device of another kind and a blocked search say so`() =
        runTest {
            val viewModel = subscribed()
            viewModel.onAction(CampAction.PickDevice(NearbyDevice("x", "Headset", likely = false)))
            assertEquals(
                DeviceProblem.UNSUPPORTED,
                viewModel.uiState.value.devices.search
                    ?.problem,
            )

            devices.problem = DeviceProblem.BLUETOOTH_OFF
            viewModel.onAction(CampAction.SearchDevices)
            assertEquals(
                DeviceProblem.BLUETOOTH_OFF,
                viewModel.uiState.value.devices.search
                    ?.problem,
            )
        }

    @Test
    fun `batteries from Goodmiles show until a device is added here`() =
        runTest {
            val viewModel = subscribed()
            val old = CampBattery("Air con", CampDeviceState.CONNECTED)
            goodmiles.value = listOf(old)
            assertEquals(listOf(old), viewModel.uiState.value.devices.views)

            val own = CampFridge("Fridge", CampDeviceState.CONNECTING, address = "f")
            devices.saveDevice(CampDevice("f", CampDeviceKind.FRIDGE, "Fridge"))
            devices.views.value = listOf(own)
            assertEquals(listOf(own), viewModel.uiState.value.devices.views)
        }

    @Test
    fun `a picked sensor is added without connecting, unless it is encrypted`() =
        runTest {
            val viewModel = subscribed()
            val sensor = NearbyDevice("s", "Sensor", likely = true, kind = CampDeviceKind.SENSOR)
            viewModel.onAction(CampAction.PickDevice(sensor))
            assertEquals(
                CampDevice("s", CampDeviceKind.SENSOR, "Sensor"),
                viewModel.uiState.value.devices.search
                    ?.identified,
            )
            viewModel.onAction(CampAction.PickDevice(sensor.copy(problem = DeviceProblem.ENCRYPTED)))
            assertEquals(
                DeviceProblem.ENCRYPTED,
                viewModel.uiState.value.devices.search
                    ?.problem,
            )
        }
}
