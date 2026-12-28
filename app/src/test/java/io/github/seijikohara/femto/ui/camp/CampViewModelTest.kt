package io.github.seijikohara.femto.ui.camp

import io.github.seijikohara.femto.data.camp.CampMap
import io.github.seijikohara.femto.data.camp.CampMapPlace
import io.github.seijikohara.femto.data.camp.CampMapStatus
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceKind
import io.github.seijikohara.femto.data.devices.CampDeviceState
import io.github.seijikohara.femto.data.devices.CampFridge
import io.github.seijikohara.femto.data.devices.DeviceProblem
import io.github.seijikohara.femto.data.devices.NearbyDevice
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.testfixtures.FakeCampDevices
import io.github.seijikohara.femto.testfixtures.FakeCampMapSource
import io.github.seijikohara.femto.testfixtures.FakeCampStore
import io.github.seijikohara.femto.testfixtures.FakeSavedPlacesStore
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.TokyoStation
import io.github.seijikohara.femto.testfixtures.fakeSavedPlace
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
