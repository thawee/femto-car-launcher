package io.github.seijikohara.femto.ui.camp

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.camp.components.LeavingChecklist
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LeavingChecklistTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun obsolete_ticks_do_not_complete_current_checklist() {
        show(CampUiState(checklist = listOf("Gas off", "Cable stowed"), ticked = setOf("Gas off", "Old item")))

        rule.onNodeWithText("${stringRes(R.string.camp_checklist)} · 1 / 2").assertExists()
        rule.onNodeWithText(stringRes(R.string.camp_return_to_drive)).assertDoesNotExist()
    }

    @Test
    fun completed_checklist_returns_to_drive() {
        var returned = false
        show(
            CampUiState(checklist = listOf("Gas off"), ticked = setOf("Gas off")),
            onReturnToDrive = { returned = true },
        )

        rule.onNodeWithText("${stringRes(R.string.camp_checklist)} · 1 / 1").assertExists()
        rule.onNodeWithText(stringRes(R.string.camp_return_to_drive)).performClickAndSettle(rule)

        assertTrue(returned)
    }

    private fun show(
        uiState: CampUiState,
        onReturnToDrive: () -> Unit = {},
    ) = rule.setContent {
        FemtoTheme {
            LeavingChecklist(uiState, here = null, onAction = {}, onReturnToDrive = onReturnToDrive)
        }
    }
}
