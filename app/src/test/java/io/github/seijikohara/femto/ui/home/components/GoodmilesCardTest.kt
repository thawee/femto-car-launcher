package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.goodmiles.GoodmilesConnection
import io.github.seijikohara.femto.data.goodmiles.GoodmilesScreen
import io.github.seijikohara.femto.data.goodmiles.GoodmilesSnapshot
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

/** The vehicle panel remains useful without live OBD. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class GoodmilesCardTest {
    @get:Rule
    val rule = createComposeRule()

    private var opened = 0
    private var screen: GoodmilesScreen? = null

    private fun setCard(
        connection: GoodmilesConnection,
        coolantC: Int? = null,
        moving: Boolean = false,
        milOn: Boolean = false,
    ) = rule.setContent {
        FemtoTheme {
            GoodmilesCard(
                snapshot = GoodmilesSnapshot(connection, coolantC = coolantC, atfC = null, milOn = milOn),
                temperatureUnit = TemperatureUnit.CELSIUS,
                onOpen = { opened++ },
                moving = moving,
                onScreen = { screen = it },
                hazeState = HazeState(),
                glassConfig = GlassConfig(),
            )
        }
    }

    @Test
    fun `an inactive card offers fuel records without live readings`() {
        setCard(GoodmilesConnection.INACTIVE)
        rule.onNodeWithText(stringRes(R.string.goodmiles_tap_to_open)).performClickAndSettle(rule)
        rule.onNodeWithText(stringRes(R.string.goodmiles_maintenance)).assertExists()
        rule.onNodeWithText(stringRes(R.string.goodmiles_fuel)).performScrollTo().performClickAndSettle(rule)
        assertEquals(GoodmilesScreen.FUEL, screen)
        assertEquals(0, opened)
    }

    @Test
    fun `a lost connection offers reconnection and speed dial`() {
        setCard(GoodmilesConnection.LOST)
        rule.onNodeWithText(stringRes(R.string.goodmiles_lost), substring = true).performClickAndSettle(rule)
        rule.onNodeWithText(stringRes(R.string.goodmiles_connection)).assertExists()
        rule.onNodeWithText(stringRes(R.string.goodmiles_speed_dial)).performClickAndSettle(rule)
        assertEquals(1, opened)
    }

    @Test
    fun `an engine warning without codes stays visible and moving hides parked actions`() {
        setCard(GoodmilesConnection.CONNECTED, moving = true, milOn = true)
        rule.onNodeWithText(stringRes(R.string.goodmiles_check_engine)).assertIsDisplayed().performClickAndSettle(rule)
        rule.onNodeWithText(stringRes(R.string.goodmiles_fuel)).assertDoesNotExist()
        rule.onNodeWithText(stringRes(R.string.goodmiles_maintenance)).assertDoesNotExist()
        rule.onNodeWithText(stringRes(R.string.goodmiles_connection)).assertDoesNotExist()
        rule.onNodeWithText(stringRes(R.string.goodmiles_engine)).performScrollTo().performClickAndSettle(rule)
        assertEquals(GoodmilesScreen.ENGINE, screen)
    }

    @Test
    fun `a connected card shows the temperature and no tap hint`() {
        setCard(GoodmilesConnection.CONNECTED, coolantC = 88)
        rule.onNodeWithText("88", substring = true).assertIsDisplayed()
        rule.onNodeWithText(stringRes(R.string.goodmiles_tap_to_open), substring = true).assertDoesNotExist()
    }
}
