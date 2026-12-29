package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertFalse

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

        compose.onNode(hasClickAction()).performClick()
        compose.onNodeWithText("22:15").assertIsDisplayed()
        assertFalse(closed)
    }
}
