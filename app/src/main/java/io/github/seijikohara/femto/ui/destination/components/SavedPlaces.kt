package io.github.seijikohara.femto.ui.destination.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.ui.common.PageButtonsFrame
import io.github.seijikohara.femto.ui.destination.DestinationAction
import io.github.seijikohara.femto.ui.destination.RenameDraft
import io.github.seijikohara.femto.ui.locale.uppercaseInResourceLanguage
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.eyebrow

@Composable
internal fun SavedPlaces(
    places: List<SavedPlace>,
    renaming: RenameDraft?,
    deleting: SavedPlace?,
    typingAllowed: Boolean,
    handOffAvailable: Boolean,
    canRoute: (PlaceTarget) -> Boolean,
    onNavigate: (target: PlaceTarget, label: String) -> Unit,
    onRoute: (PlaceTarget) -> Unit,
    onAction: (DestinationAction) -> Unit,
    modifier: Modifier = Modifier,
) = Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    var category by rememberSaveable { mutableStateOf<PlaceCategory?>(null) }
    val editingPlace = renaming?.takeIf { typingAllowed }?.let { draft -> places.firstOrNull { it.id == draft.id } }
    Text(
        text = stringResource(R.string.destination_saved_places).uppercaseInResourceLanguage(),
        style = MaterialTheme.typography.eyebrow(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (editingPlace != null) {
        PlacePresetEditor(
            place = editingPlace,
            draft = renaming,
            onAction = onAction,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    } else {
        deleting?.let { place ->
            DeletedPlaceRow(place = place, onUndo = { onAction(DestinationAction.UndoDelete) })
        }
        val available = places.mapTo(mutableSetOf()) { it.category }
        val selected = category?.takeIf { it in available }
        if (available.any { it != PlaceCategory.UNCATEGORIZED }) {
            PlaceCategoryChoices(selected = selected, available = available, onSelect = { category = it })
        }
        val filtered = places.filter { selected == null || it.category == selected }
        if (filtered.isEmpty()) {
            // Not beside an Undo: the last place is not gone yet.
            if (deleting == null) {
                Text(
                    text = stringResource(R.string.destination_no_saved_places),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val listState = rememberLazyListState()
            PageButtonsFrame(scroll = listState, modifier = Modifier.fillMaxWidth().weight(1f)) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(filtered, key = { it.id }) { place ->
                        SavedPlaceDisplayRow(
                            place = place,
                            editable = typingAllowed,
                            navigable = handOffAvailable,
                            routable = canRoute(place.target),
                            onNavigate = { onNavigate(place.target, place.title) },
                            onRoute = { onRoute(place.target) },
                            onRenameStart = { onAction(DestinationAction.StartRename(place.id)) },
                            onDelete = { onAction(DestinationAction.DeletePlace(place.id)) },
                        )
                    }
                }
            }
        }
    }
}

/** Stands in for the row of a deleted [place] until the delete can no longer be undone. */
@Composable
private fun DeletedPlaceRow(
    place: SavedPlace,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(
        text = stringResource(R.string.destination_place_deleted, place.title),
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
    )
    Button(onClick = onUndo, modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget)) {
        Text(text = stringResource(R.string.undo), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun PlaceCategoryChoices(
    selected: PlaceCategory?,
    onSelect: (PlaceCategory?) -> Unit,
    modifier: Modifier = Modifier,
    available: Set<PlaceCategory>? = null,
) = FlowRow(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    val categories = PlaceCategory.entries - PlaceCategory.UNCATEGORIZED + PlaceCategory.UNCATEGORIZED
    val choices = if (available == null) categories else listOf(null) + categories.filter { it in available }
    choices.forEach { category ->
        FilterChip(
            selected = selected == category,
            onClick = { onSelect(category) },
            label = {
                Text(
                    text = stringResource(category.labelResource),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
        )
    }
}

internal val PlaceCategory?.labelResource: Int
    get() = when (this) {
        null -> R.string.place_category_all
        PlaceCategory.UNCATEGORIZED -> R.string.place_category_uncategorized
        PlaceCategory.HOME -> R.string.place_category_home
        PlaceCategory.WORK -> R.string.place_category_work
        PlaceCategory.CAMPSITE -> R.string.place_category_campsite
        PlaceCategory.FREE_OVERNIGHT -> R.string.place_category_free_overnight
        PlaceCategory.WATER -> R.string.place_category_water
        PlaceCategory.TOILET -> R.string.place_category_toilet
        PlaceCategory.DUMP_POINT -> R.string.place_category_dump_point
        PlaceCategory.COOKING_GAS -> R.string.place_category_cooking_gas
        PlaceCategory.LAUNDRY -> R.string.place_category_laundry
    }
