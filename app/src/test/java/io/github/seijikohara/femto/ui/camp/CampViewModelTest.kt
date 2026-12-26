package io.github.seijikohara.femto.ui.camp

import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.testfixtures.FakeCampStore
import io.github.seijikohara.femto.testfixtures.FakeSavedPlacesStore
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.TokyoStation
import io.github.seijikohara.femto.testfixtures.fakeSavedPlace
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

private val Drift = PlaceTarget.Point(TokyoStation.latitude + 0.0005, TokyoStation.longitude)
private val NextCamp = PlaceTarget.Point(TokyoStation.latitude + 0.01, TokyoStation.longitude)

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CampViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private val store = FakeCampStore()

    private fun TestScope.subscribed(places: FakeSavedPlacesStore = FakeSavedPlacesStore()): CampViewModel =
        CampViewModel(store, places).also { viewModel ->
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
}
