package io.github.seijikohara.femto.ui.camp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w853dp-h512dp")
class CampPanelModeTest {
    @get:Rule(order = 0)
    val requestedWindowSize = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    @Test
    fun sleep_returns_to_camp_and_drive_closes_without_changing_camp_controls() {
        var closed = false
        val actions = mutableListOf<CampAction>()
        compose.setContent {
            var sleeping by remember { mutableStateOf(false) }
            FemtoTheme {
                CampPanel(
                    uiState = CampUiState(checklist = listOf("Secure the camper"), ticked = setOf("Secure the camper")),
                    weather = null,
                    here = null,
                    formats = CampFormats(true, SpeedUnit.KILOMETERS_PER_HOUR, TemperatureUnit.CELSIUS),
                    links = CampLinks(onNavigate = { _, _ -> }, onOpenUrl = {}, onOpenPlaces = {}, onOpenWeather = {}),
                    onAction = { actions += it },
                    onClose = { closed = true },
                    nightClock = sleeping,
                    onNightClockChange = { sleeping = it },
                )
            }
        }

        compose.onNodeWithText("Camp").assertIsSelected()
        compose.onNodeWithText("Sleep").performClick()
        compose.onNodeWithText("Blackout").assertIsDisplayed().performClick()
        compose.onNodeWithText("Tap to wake").performClick()
        compose.onNode(hasText("Camp") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText("Camp").assertIsSelected()
        assertFalse(closed)
        assertEquals(emptyList(), actions)

        compose.onNodeWithText("Drive").performClick()
        assertEquals(true, closed)
        assertEquals(emptyList(), actions)
    }
}
