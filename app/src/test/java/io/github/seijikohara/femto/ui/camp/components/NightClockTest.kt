package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class NightClockTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun blackoutHidesClockAndTapWakesWithoutClosing() {
        var closed = false
        val fixedClock = Clock.fixed(Instant.parse("2026-12-29T22:15:00Z"), ZoneOffset.UTC)
        compose.setContent {
            FemtoTheme {
                NightClockFace(
                    is24Hour = true,
                    onClose = { closed = true },
                    clock = fixedClock,
                )
            }
        }

        compose.onNodeWithText("22:15").assertIsDisplayed()
        compose.onNodeWithText("Blackout").performClick()
        compose.onNodeWithText("22:15").assertDoesNotExist()
        assertFalse(closed)

        compose.onNodeWithText("Tap to wake").assertIsDisplayed().performClick()
        compose.onNodeWithText("22:15").assertIsDisplayed()
        assertFalse(closed)

        compose.onNodeWithText("Camp").performClick()
        assertTrue(closed)
    }

    @Test
    @Config(qualifiers = "w320dp-h240dp")
    fun compact_display_keeps_the_clock_and_both_exit_actions_visible() {
        val fixedClock = Clock.fixed(Instant.parse("2026-12-29T23:59:00Z"), ZoneOffset.UTC)
        compose.setContent {
            FemtoTheme {
                NightClockFace(is24Hour = false, onClose = {}, clock = fixedClock)
            }
        }

        compose.onNode(hasText("11:59", substring = true)).assertIsDisplayed()
        compose.onNodeWithText("Camp").assertIsDisplayed()
        compose.onNodeWithText("Blackout").assertIsDisplayed()
    }
}
