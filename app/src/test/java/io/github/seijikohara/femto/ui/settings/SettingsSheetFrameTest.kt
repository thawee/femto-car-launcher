package io.github.seijikohara.femto.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Settings sheet opens fully on the head-unit geometry: its first row and its last are both in reach without a
 * swipe, among them the page buttons and the "Update to" row of the dashboard's update prompt.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class SettingsSheetFrameTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the sheet opens with its top and its bottom in sight`() {
        setSheet()

        rule.onNodeWithTag(TOP_ROW).assertIsDisplayed()
        rule.onNodeWithTag(BOTTOM_ROW).assertIsDisplayed()
    }

    private fun setSheet() =
        rule.setContent {
            FemtoTheme {
                SettingsSheetFrame(onDismiss = {}, fullscreen = false) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.align(Alignment.TopCenter).row(TOP_ROW))
                        Box(modifier = Modifier.align(Alignment.BottomCenter).row(BOTTOM_ROW))
                    }
                }
            }
        }

    private fun Modifier.row(tag: String) =
        fillMaxWidth()
            .height(FemtoDimens.MinTouchTarget)
            .testTag(tag)

    private companion object {
        const val TOP_ROW = "top row"
        const val BOTTOM_ROW = "bottom row"
    }
}
