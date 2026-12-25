package io.github.seijikohara.femto.ui.settings.components

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.SettingsForCapture
import io.github.seijikohara.femto.testfixtures.routingOfferedSettingsState
import io.github.seijikohara.femto.ui.settings.SettingsCategoryId
import io.github.seijikohara.femto.ui.settings.SettingsUiState
import io.github.seijikohara.femto.ui.settings.visibleSettingsCategories
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * The update dot on the Settings category list and rail reaches the badged
 * entry, read the way an accessibility service reads it: "Select Updates"
 * followed by "Update available". The screenshot goldens cannot tell the dot
 * is announced, or on which entry. The rail items also keep the automotive tap
 * target and stay reachable on a head-unit-height screen, all nine of them
 * including Navigation, whose external app picker works with every map backend.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class SettingsCategoryListTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val selectUpdates =
        context.getString(R.string.settings_category_select, context.getString(R.string.settings_section_updates))
    private val updateAvailable = context.getString(R.string.update_available)

    private val selectNavigation = selectDescription(SettingsCategoryId.NAVIGATION)

    private val routingOffered = routingOfferedSettingsState()

    private fun setList(
        badged: Set<SettingsCategoryId> = emptySet(),
        categories: List<SettingsCategoryId> = SettingsCategoryId.entries,
    ) {
        rule.setContent {
            FemtoTheme {
                SettingsCategoryList(
                    categories = categories,
                    selectedId = SettingsCategoryId.APPEARANCE,
                    onSelect = {},
                    badged = badged,
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `a badged Updates row announces the update after its own label`() {
        setList(badged = setOf(SettingsCategoryId.UPDATES))

        rule.onNode(hasContentDescription(selectUpdates) and hasContentDescription(updateAvailable)).assertExists()
    }

    @Test
    fun `no row announces an update without the badge`() {
        setList(badged = emptySet())

        rule.onNodeWithContentDescription(updateAvailable).assertDoesNotExist()
    }

    @Test
    fun `a badged Updates rail item announces the update after its own label`() {
        setRail(badged = setOf(SettingsCategoryId.UPDATES))

        rule.onNode(hasContentDescription(selectUpdates) and hasContentDescription(updateAvailable)).assertExists()
    }

    // Every category, Navigation included: the nine entries a build that offers routing lists, the most the rail
    // ever holds, so the last one (System) is reached by scrolling at the head unit's height.
    @Test
    fun `every rail item keeps the automotive tap target and selects its category`() {
        val selected = mutableListOf<SettingsCategoryId>()
        setRail(badged = emptySet(), onSelect = { selected += it })

        SettingsCategoryId.entries.forEach { id ->
            rule
                .onNodeWithContentDescription(selectDescription(id))
                .performScrollTo()
                .assertHeightIsAtLeast(FemtoDimens.MinTouchTarget)
                .performClick()
        }

        assertEquals(SettingsCategoryId.entries.toList(), selected)
        rule.waitForIdle()
    }

    @Test
    fun `Navigation is listed for the external app picker`() {
        val categories = visibleSettingsCategories()

        assertEquals(SettingsCategoryId.entries.toList(), categories)
    }

    @Test
    fun `Navigation is listed after Map where routing is offered`() {
        val categories = visibleSettingsCategories()

        assertEquals(SettingsCategoryId.entries.toList(), categories)
        assertEquals(SettingsCategoryId.MAP, categories[categories.indexOf(SettingsCategoryId.NAVIGATION) - 1])
    }

    @Test
    fun `the rail always lists Navigation`() {
        setRail(categories = visibleSettingsCategories())

        rule.onNodeWithContentDescription(selectNavigation).performScrollTo().assertExists()
    }

    @Test
    fun `the narrow list always lists Navigation`() {
        setList(categories = visibleSettingsCategories())

        rule.onNodeWithContentDescription(selectNavigation).performScrollTo().assertExists()
    }

    @Test
    fun `the rail shows Navigation where routing is offered`() {
        setRail(categories = visibleSettingsCategories())

        rule.onNodeWithContentDescription(selectNavigation).performScrollTo().assertExists()
    }

    @Test
    fun `the narrow list shows Navigation where routing is offered`() {
        setList(categories = visibleSettingsCategories())

        rule.onNodeWithContentDescription(selectNavigation).performScrollTo().assertExists()
    }

    @Test
    fun `Navigation retains its app picker when built-in routing becomes unavailable`() {
        var uiState by mutableStateOf(routingOffered)
        rule.setContent { SettingsForCapture(initialCategory = SettingsCategoryId.NAVIGATION, uiState = uiState) }
        rule.onNodeWithText("Reroute automatically").assertExists()

        uiState = SettingsUiState.Initial
        rule.waitForIdle()

        rule.onNodeWithText("Reroute automatically").assertDoesNotExist()
        rule.onNodeWithContentDescription(selectNavigation).performScrollTo().assertExists()
        rule.onNodeWithText("Preferred app").assertExists()
    }

    private fun setRail(
        badged: Set<SettingsCategoryId> = emptySet(),
        onSelect: (SettingsCategoryId) -> Unit = {},
        categories: List<SettingsCategoryId> = SettingsCategoryId.entries,
    ) {
        rule.setContent {
            FemtoTheme {
                SettingsCategoryRail(
                    categories = categories,
                    selectedId = SettingsCategoryId.APPEARANCE,
                    onSelect = onSelect,
                    badged = badged,
                )
            }
        }
        rule.waitForIdle()
    }

    private fun selectDescription(id: SettingsCategoryId) =
        context.getString(R.string.settings_category_select, context.getString(id.titleRes))
}
