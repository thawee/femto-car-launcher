package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h720dp-land-mdpi")
class PageButtonsFrameTest {
    @get:Rule
    val rule = createComposeRule()

    private val scroll = ScrollState(0)

    private fun setFrame(contentHeight: Dp) =
        rule.setContent {
            FemtoTheme {
                PageButtonsFrame(scroll = scroll, modifier = Modifier.size(400.dp)) {
                    Box(Modifier.verticalScroll(scroll)) { Spacer(Modifier.height(contentHeight)) }
                }
            }
        }

    private fun button(description: Int) = rule.onNodeWithContentDescription(stringRes(description))

    @Test
    fun page_down_keeps_part_of_the_last_page_in_sight_and_page_up_returns() {
        setFrame(contentHeight = 2_000.dp)
        button(R.string.page_up).assertIsNotEnabled()
        button(R.string.page_down).performClickAndSettle(rule)
        assertTrue(scroll.value in 1 until 400)
        button(R.string.page_up).assertIsEnabled().performClickAndSettle(rule)
        assertEquals(0, scroll.value)
    }

    @Test
    fun a_lazy_list_longer_than_its_space_shows_the_buttons() {
        rule.setContent {
            val list = rememberLazyListState()
            FemtoTheme {
                PageButtonsFrame(scroll = list, modifier = Modifier.size(400.dp)) {
                    LazyColumn(state = list) { items(10) { Spacer(Modifier.height(64.dp)) } }
                }
            }
        }
        button(R.string.page_down).assertIsEnabled()
    }

    @Test
    fun content_that_fits_shows_no_buttons() {
        setFrame(contentHeight = 100.dp)
        button(R.string.page_down).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w853dp-h512dp-land-mdpi")
    fun a_small_screen_shows_no_buttons() {
        setFrame(contentHeight = 2_000.dp)
        button(R.string.page_down).assertDoesNotExist()
    }
}
