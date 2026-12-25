package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.seijikohara.femto.data.places.NavigationApp
import io.github.seijikohara.femto.data.routing.NavigationSettings
import io.github.seijikohara.femto.testfixtures.MainLooperDrainRule
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.ui.settings.NavigationSettingsUi
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsUiState
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w853dp-h900dp-mdpi")
class NavigationAppPickerRowTest {
    @get:Rule(order = 0)
    val windowSize = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val mainLooper = MainLooperDrainRule()

    @get:Rule(order = 2)
    val rule = createComposeRule()

    private val actions = mutableListOf<SettingsAction>()
    private val app = NavigationApp("com.example.directions", "Directions")

    private fun setSection(preferred: String? = null) {
        rule.setContent {
            FemtoTheme {
                NavigationSection(
                    uiState = SettingsUiState.Initial.copy(
                        navigation = NavigationSettingsUi(
                            settings = NavigationSettings.Default.copy(preferredAppPackage = preferred),
                            apps = listOf(app),
                        ),
                    ),
                    onAction = { actions += it },
                )
            }
        }
    }

    @Test
    fun `external app selection is offered without built-in routing`() {
        setSection()

        rule.onNodeWithText("Reroute automatically").assertDoesNotExist()
        rule.onNodeWithText("Preferred app").assertExists().performClick()
        rule.onNode(hasText("System default") and isSelected()).assertExists()
        rule.onNodeWithText(app.label, substring = true).performClick()
        rule.waitForIdle()

        assertEquals(listOf<SettingsAction>(SettingsAction.SetPreferredNavigationApp(app.packageName)), actions)
    }

    @Test
    fun `an unavailable saved app shows the fallback and can be cleared`() {
        setSection(preferred = "com.example.removed")

        rule.onNodeWithText("Saved app unavailable. Using system default.").assertExists()
        rule.onNodeWithText("Preferred app").performClick()
        rule.onNodeWithText("System default").assertIsSelected().performClick()
        rule.waitForIdle()

        assertEquals(listOf<SettingsAction>(SettingsAction.SetPreferredNavigationApp(null)), actions)
    }
}
