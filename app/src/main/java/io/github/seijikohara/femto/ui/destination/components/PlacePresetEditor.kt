package io.github.seijikohara.femto.ui.destination.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.ArrowUpToLine
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pin
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceIcon
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.ui.common.imageVector
import io.github.seijikohara.femto.ui.destination.DestinationAction
import io.github.seijikohara.femto.ui.destination.RenameDraft
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.PreviewLightDark

/** One draft owns every field, so Cancel and the motion gate discard all edits together. */
@Composable
internal fun PlacePresetEditor(
    place: SavedPlace,
    draft: RenameDraft,
    onAction: (DestinationAction) -> Unit,
    modifier: Modifier = Modifier,
) = Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    SavedPlaceRenameRow(
        text = draft.text,
        storedName = place.name,
        savedAs = place.label,
        onTextChange = { onAction(DestinationAction.RenameChanged(it)) },
        onSave = { onAction(DestinationAction.SaveRename) },
        onCancel = { onAction(DestinationAction.CancelRename) },
    )
    Column(
        modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    ) {
        Text(text = stringResource(R.string.place_category), style = MaterialTheme.typography.bodyLarge)
        PlaceCategoryChoices(
            selected = draft.category,
            onSelect = { category -> category?.let { onAction(DestinationAction.PlaceCategoryChanged(it)) } },
        )
        Text(text = stringResource(R.string.place_icon), style = MaterialTheme.typography.bodyLarge)
        PlaceIconChoices(draft = draft, onAction = onAction)
        FilterChip(
            selected = draft.pinned,
            onClick = { onAction(DestinationAction.PlacePinnedChanged(!draft.pinned)) },
            label = {
                Text(
                    text = stringResource(R.string.place_pin_dashboard),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            leadingIcon = { FemtoIcon(imageVector = Lucide.Pin, contentDescription = null) },
            modifier = Modifier.fillMaxWidth().heightIn(min = FemtoDimens.MinTouchTarget),
        )
        if (draft.pinned) {
            FilterChip(
                selected = draft.moveToFirst,
                onClick = { onAction(DestinationAction.MovePinToFirst) },
                label = {
                    Text(
                        text = stringResource(R.string.place_move_pin_first),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                leadingIcon = { FemtoIcon(imageVector = Lucide.ArrowUpToLine, contentDescription = null) },
                modifier = Modifier.fillMaxWidth().heightIn(min = FemtoDimens.MinTouchTarget),
            )
        }
    }
}

@Composable
private fun PlaceIconChoices(
    draft: RenameDraft,
    onAction: (DestinationAction) -> Unit,
    modifier: Modifier = Modifier,
) = FlowRow(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    (listOf(null) + PlaceIcon.entries).forEach { icon ->
        FilterChip(
            selected = draft.icon == icon,
            onClick = { onAction(DestinationAction.PlaceIconChanged(icon)) },
            label = { Text(text = stringResource(icon.labelResource), style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = {
                FemtoIcon(
                    imageVector = (icon ?: draft.category.defaultIcon).imageVector,
                    contentDescription = null,
                )
            },
            modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
        )
    }
}

private val PlaceIcon?.labelResource: Int
    get() = when (this) {
        null -> R.string.place_icon_default
        PlaceIcon.MAP_PIN -> R.string.place_icon_map_pin
        PlaceIcon.HOME -> R.string.place_category_home
        PlaceIcon.BRIEFCASE -> R.string.place_icon_briefcase
        PlaceIcon.STAR -> R.string.place_icon_star
        PlaceIcon.HEART -> R.string.place_icon_heart
        PlaceIcon.SHOPPING_BAG -> R.string.place_icon_shopping_bag
        PlaceIcon.COFFEE -> R.string.place_icon_coffee
        PlaceIcon.TENT -> R.string.place_icon_tent
        PlaceIcon.MOON -> R.string.place_icon_moon
        PlaceIcon.DROPLETS -> R.string.place_category_water
        PlaceIcon.PERSON -> R.string.place_icon_person
        PlaceIcon.RECYCLE -> R.string.place_icon_recycle
        PlaceIcon.FLAME -> R.string.place_icon_flame
        PlaceIcon.WASHING_MACHINE -> R.string.place_icon_washing_machine
    }

@PreviewLightDark
@Composable
private fun PlacePresetEditorPreview() {
    FemtoTheme {
        PlacePresetEditor(
            place = SavedPlace(1L, "Station", PlaceTarget.Query("Station")),
            draft = RenameDraft(1L, "", pinned = true),
            onAction = {},
        )
    }
}
