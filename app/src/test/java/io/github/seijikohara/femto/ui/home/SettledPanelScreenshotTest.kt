package io.github.seijikohara.femto.ui.home

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.DestinationPanelUnderTest
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import io.github.seijikohara.femto.testfixtures.TokyoStation
import io.github.seijikohara.femto.testfixtures.destinationState
import io.github.seijikohara.femto.testfixtures.fakeSavedPlace
import io.github.seijikohara.femto.testfixtures.goldenPath
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.destination.LastFix
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Goldens of panel states that show only once the panel has settled or been tapped, which a plain capture is too early for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettledPanelScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun apps_pages_editing() {
        rule.setContent { FemtoTheme { AppsPagesSample(pins = 8) } }
        rule.onNodeWithContentDescription(stringRes(R.string.drawer_edit)).performClickAndSettle(rule)
        captureSettled("apps-pages-mainstream-1280x720-editing")
    }

    // A traveller's list on the mainstream head unit: more places than fit, so the page buttons show, the camp types
    // to choose between, and a place just deleted that can still come back.
    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun destination_panel_camp_places() {
        rule.setContent {
            FemtoTheme {
                DestinationPanelUnderTest(
                    uiState =
                        destinationState(
                            places = CampPlaces.drop(1),
                            deleting = CampPlaces.first(),
                            routeAvailable = true,
                            geocoderAvailable = true,
                        ),
                    lastFix = LastFix(TokyoStation, elapsedRealtimeNanos = 0L),
                )
            }
        }
        captureSettled("destination-panel-mainstream-1280x720-camp-places")
    }

    private fun captureSettled(name: String) =
        rule.onRoot().captureRoboImage(filePath = goldenPath(name), roborazziOptions = ScreenshotCompareOptions)
}

private val CampPlaces =
    listOf(
        "Old car park" to PlaceCategory.FREE_OVERNIGHT,
        "River camp" to PlaceCategory.CAMPSITE,
        "Temple car park" to PlaceCategory.FREE_OVERNIGHT,
        "Village tap" to PlaceCategory.WATER,
        "Rest area" to PlaceCategory.TOILET,
        "Town dump point" to PlaceCategory.DUMP_POINT,
        "Gas shop" to PlaceCategory.COOKING_GAS,
        "Wash and dry" to PlaceCategory.LAUNDRY,
        "Hill viewpoint" to PlaceCategory.CAMPSITE,
    ).mapIndexed { index, (label, category) ->
        fakeSavedPlace(id = index + 1L, label = label, target = TokyoStation).copy(category = category)
    }
