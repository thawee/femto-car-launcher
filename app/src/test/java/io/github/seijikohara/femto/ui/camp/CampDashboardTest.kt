package io.github.seijikohara.femto.ui.camp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.home.LocationReading
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/** The camp panel is for a standing vehicle: the dock opens it only then, and driving off closes it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
class CampDashboardTest {
    @get:Rule
    val rule = createComposeRule()

    private var moving by mutableStateOf(false)
    private val actions = mutableListOf<HomeAction>()

    private fun setDashboard() =
        rule.setContent {
            FemtoTheme {
                TestDashboard(
                    uiState =
                        DashboardFixtures.state.copy(locationReading = LocationReading.NoPermission, moving = moving),
                    onAction = { actions += it },
                )
            }
        }

    private fun campButton() = rule.onNodeWithContentDescription(stringRes(R.string.nav_camp))

    private fun panel() = rule.onNodeWithText(stringRes(R.string.cabin_mode_sleep))

    @Test
    fun driving_off_closes_the_panel() {
        setDashboard()
        campButton().performClickAndSettle(rule)
        panel().assertExists()

        moving = true
        rule.waitForIdle()

        panel().assertDoesNotExist()
        assertEquals(emptyList(), actions)
    }

    @Test
    fun while_driving_the_button_asks_to_say_why_not() {
        moving = true
        setDashboard()

        campButton().performClickAndSettle(rule)

        panel().assertDoesNotExist()
        assertEquals(listOf<HomeAction>(HomeAction.OpenCamp), actions)
    }
}
