package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.volume.MediaVolume
import io.github.seijikohara.femto.data.volume.VolumeStep
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.testfixtures.endIdle
import io.github.seijikohara.femto.testfixtures.fakeSystemStatus
import io.github.seijikohara.femto.testfixtures.finishTransitions
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.settleAndHoldClock
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The dock's Volume button and the panel it opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class VolumePopupTest {
    @get:Rule(order = 0)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val actions = mutableListOf<HomeAction>()
    private var volume by mutableStateOf(MediaVolume(percent = 40, muted = false))

    private fun button(label: Int) = rule.onNodeWithContentDescription(stringRes(label))

    private fun openPanel(position: DockPosition = DockPosition.BOTTOM) {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(),
                    onAction = { actions += it },
                    position = position,
                    volume = volume,
                )
            }
        }
        button(R.string.nav_volume).performClickAndSettle(rule)
    }

    @Test
    fun each_button_dispatches_its_step() {
        openPanel()
        listOf(R.string.volume_mute, R.string.volume_down, R.string.volume_up).forEach {
            button(it).performClickAndSettle(rule)
        }
        assertEquals(
            listOf(VolumeStep.TOGGLE_MUTE, VolumeStep.DOWN, VolumeStep.UP).map { HomeAction.StepVolume(it) },
            actions.toList(),
        )
    }

    @Test
    fun every_button_is_a_full_tap_target_beside_a_rail_too() {
        openPanel(DockPosition.LEFT)
        listOf(R.string.volume_mute, R.string.volume_down, R.string.volume_up).forEach {
            button(it)
                .assertIsDisplayed()
                .assertWidthIsAtLeast(FemtoDimens.MinTouchTarget)
                .assertHeightIsAtLeast(FemtoDimens.MinTouchTarget)
        }
    }

    @Test
    fun a_mute_is_named_and_can_be_undone() {
        openPanel()
        rule.onNodeWithText("40%").assertIsDisplayed()
        volume = volume.copy(muted = true)
        rule.waitForIdle()
        rule.onNodeWithText(stringRes(R.string.volume_muted)).assertIsDisplayed()
        button(R.string.volume_unmute).assertIsDisplayed()
    }

    @Test
    fun holding_plus_repeats_and_letting_go_adds_nothing() {
        openPanel()
        rule.settleAndHoldClock()
        button(R.string.volume_up).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1_000L)
        val whileHeld = actions.size
        assertTrue(whileHeld in 2..4, "$whileHeld steps in a second")
        button(R.string.volume_up).performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1_000L)
        assertEquals(whileHeld, actions.size)
        rule.endIdle()
    }

    @Test
    fun the_panel_closes_by_itself_five_seconds_after_the_last_press() {
        openPanel()
        rule.settleAndHoldClock()
        rule.mainClock.advanceTimeBy(4_000L)
        button(R.string.volume_up).performClick()
        rule.mainClock.advanceTimeBy(4_000L)
        button(R.string.volume_up).assertIsDisplayed()
        rule.mainClock.advanceTimeBy(2_000L)
        rule.finishTransitions()
        rule.onAllNodesWithContentDescription(stringRes(R.string.volume_up)).assertCountEquals(0)
        rule.endIdle()
    }

    @Test
    fun a_tap_on_the_button_closes_an_open_panel_and_a_later_one_opens_it() {
        var now = 1_000L
        val state = VolumePopupState { now }
        state.toggle()
        assertTrue(state.expanded)
        // The finger lands outside the panel, which closes it, and lifts on the button.
        state.close()
        now += 100L
        state.toggle()
        assertFalse(state.expanded)
        now += 1_000L
        state.toggle()
        assertTrue(state.expanded)
    }

    @Test
    fun a_head_unit_that_sets_the_volume_itself_says_so() {
        volume = volume.copy(adjustable = false)
        openPanel()
        rule.onNodeWithText(stringRes(R.string.volume_fixed)).assertIsDisplayed()
    }
}
