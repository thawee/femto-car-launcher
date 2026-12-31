package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.composables.icons.lucide.Circle
import com.composables.icons.lucide.CircleCheckBig
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Navigation
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Plus
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.ui.camp.CampAction
import io.github.seijikohara.femto.ui.camp.CampUiState
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.settings.components.TextEntryDialog
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon

@Composable
private fun builtInChecklist(): List<String> =
    listOf(
        stringResource(R.string.camp_check_roof),
        stringResource(R.string.camp_check_gas),
        stringResource(R.string.camp_check_step),
        stringResource(R.string.camp_check_power),
        stringResource(R.string.camp_check_outside),
    )

/** What to go through before driving off. A tap ticks an item, or opens it to change while editing. */
@Composable
internal fun LeavingChecklist(
    uiState: CampUiState,
    here: PlaceTarget.Point?,
    onAction: (CampAction) -> Unit,
    modifier: Modifier = Modifier,
    onReturnToDrive: () -> Unit = {},
) {
    val items = uiState.checklist ?: builtInChecklist()
    val completed = items.count { it in uiState.ticked }
    // The item in the dialog; an empty one is new.
    var edited by remember { mutableStateOf<String?>(null) }
    edited?.let { item ->
        TextEntryDialog(
            title = stringResource(if (item.isEmpty()) R.string.camp_checklist_add else R.string.camp_checklist_edit),
            hint = stringResource(R.string.camp_checklist_hint),
            initialValue = item,
            saveLabel = stringResource(R.string.camp_save),
            clearLabel = stringResource(if (item.isEmpty()) R.string.settings_cancel else R.string.camp_delete),
            onSave = { text ->
                onAction(
                    CampAction.SetChecklist(
                        if (item.isEmpty()) {
                            items + text
                        } else {
                            items.map {
                                if (it ==
                                    item
                                ) {
                                    text
                                } else {
                                    it
                                }
                            }
                        },
                    ),
                )
                edited = null
            },
            onClear = {
                if (item.isNotEmpty()) onAction(CampAction.SetChecklist(items - item))
                edited = null
            },
            onDismiss = { edited = null },
            isValid = { it.isNotBlank() },
        )
    }
    Column(modifier = modifier) {
        CampSectionTitle(
            text = stringResource(
                R.string.camp_checklist_progress,
                stringResource(R.string.camp_checklist),
                "$completed",
                "${items.size}",
            ),
            modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
        ) {
            if (uiState.ticked.isNotEmpty() && !uiState.editing) {
                CampTextButton(
                    label = stringResource(R.string.camp_checklist_clear),
                    onClick = { onAction(CampAction.ClearTicks) },
                )
            }
        }
        if (items.isNotEmpty() && !uiState.editing) {
            LinearProgressIndicator(
                progress = { completed.toFloat() / items.size },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        items.forEach { item ->
            val ticked = item in uiState.ticked
            ChecklistRow(
                text = item,
                icon =
                    when {
                        uiState.editing -> Lucide.Pencil
                        ticked -> Lucide.CircleCheckBig
                        else -> Lucide.Circle
                    },
                highlighted = ticked && !uiState.editing,
                modifier =
                    if (uiState.editing) {
                        Modifier.clickable(role = Role.Button) { edited = item }
                    } else {
                        Modifier.toggleable(
                            value = ticked,
                            role = Role.Checkbox,
                        ) { onAction(CampAction.Tick(item, here)) }
                    },
            )
        }
        if (!uiState.editing && items.isNotEmpty() && completed == items.size) {
            CampButton(
                icon = Lucide.Navigation,
                label = stringResource(R.string.camp_return_to_drive),
                onClick = onReturnToDrive,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (uiState.editing) {
            ChecklistRow(
                text = stringResource(R.string.camp_checklist_add),
                icon = Lucide.Plus,
                highlighted = false,
                modifier = Modifier.clickable(role = Role.Button) { edited = "" },
            )
        }
    }
}

@Composable
private fun ChecklistRow(
    text: String,
    icon: ImageVector,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) = Row(
    modifier =
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .then(modifier)
            .fillMaxWidth()
            .heightIn(min = FemtoDimens.MinTouchTarget)
            .padding(horizontal = FemtoDimens.CardSectionGap),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardPadding),
    verticalAlignment = Alignment.CenterVertically,
) {
    FemtoIcon(
        imageVector = icon,
        contentDescription = null,
        tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(FemtoDimens.ControlIconSize),
    )
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.contentDirection(),
        color = if (highlighted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}
