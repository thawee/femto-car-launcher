package io.github.seijikohara.femto.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.fakeSavedPlace
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class DestinationShortcutsTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `tapping the second home sends exactly its point and name`() {
        val city = fakeSavedPlace(name = "City").copy(category = PlaceCategory.HOME, dashboardOrder = 0L)
        val coast =
            fakeSavedPlace(id = 2L, target = PlaceTarget.Point(47.6, -122.3), name = "Coast")
                .copy(category = PlaceCategory.HOME, dashboardOrder = 1L)
        val actions = mutableListOf<HomeAction>()
        rule.setContent {
            FemtoTheme {
                TestDashboard(
                    uiState = HomeUiState.Initial.copy(pinnedPlaces = listOf(city, coast)),
                    onAction = { actions += it },
                )
            }
        }
        rule.onNodeWithText(city.title).assertIsDisplayed()
        rule.onNodeWithText(coast.title).assertIsDisplayed().performClickAndSettle(rule)
        assertEquals(listOf<HomeAction>(HomeAction.Navigate(coast.target, coast.title)), actions)
    }
}
