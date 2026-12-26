package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.goodmiles.GoodmilesConnection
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

/** The Goodmiles card opens the app in every state, and says so when Goodmiles is not running. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class GoodmilesCardTest {
    @get:Rule
    val rule = createComposeRule()

    private var opened = 0

    private fun setCard(
        connection: GoodmilesConnection,
        coolantC: Int? = null,
    ) = rule.setContent {
        FemtoTheme {
            GoodmilesCard(
                snapshot = GoodmilesSnapshot(connection, coolantC = coolantC, atfC = null),
                temperatureUnit = TemperatureUnit.CELSIUS,
                onOpen = { opened++ },
                hazeState = HazeState(),
                glassConfig = GlassConfig(),
            )
        }
    }

    @Test
    fun `an inactive card asks for a tap and opens Goodmiles`() {
        setCard(GoodmilesConnection.INACTIVE)
        rule.onNodeWithText(stringRes(R.string.notification_update_text), substring = true).performClickAndSettle(rule)
        assertEquals(1, opened)
    }

    @Test
    fun `a lost connection is named and still opens Goodmiles`() {
        setCard(GoodmilesConnection.LOST)
        rule.onNodeWithText(stringRes(R.string.goodmiles_lost), substring = true).performClickAndSettle(rule)
        assertEquals(1, opened)
    }

    @Test
    fun `a connected card shows the temperature and no tap hint`() {
        setCard(GoodmilesConnection.CONNECTED, coolantC = 88)
        rule.onNodeWithText("88", substring = true).assertIsDisplayed()
        rule.onNodeWithText(stringRes(R.string.notification_update_text), substring = true).assertDoesNotExist()
    }
}
