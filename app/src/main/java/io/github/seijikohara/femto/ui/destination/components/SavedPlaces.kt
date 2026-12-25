package io.github.seijikohara.femto.ui.destination.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.ui.destination.DestinationAction
import io.github.seijikohara.femto.ui.destination.RenameDraft
import io.github.seijikohara.femto.ui.locale.uppercaseInResourceLanguage
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.eyebrow

@Composable
internal fun SavedPlaces(
    places: List<SavedPlace>,
    renaming: RenameDraft?,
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
        val available = places.mapTo(mutableSetOf()) { it.category }
        val selected = category?.takeIf { it in available }
        if (available.any { it != PlaceCategory.UNCATEGORIZED }) {
            PlaceCategoryChoices(selected = selected, available = available, onSelect = { category = it })
        }
        val filtered = places.filter { selected == null || it.category == selected }
        if (filtered.isEmpty()) {
            Text(
                text = stringResource(R.string.destination_no_saved_places),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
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

@Composable
internal fun PlaceCategoryChoices(
    selected: PlaceCategory?,
    onSelect: (PlaceCategory?) -> Unit,
    modifier: Modifier = Modifier,
    available: Set<PlaceCategory>? = null,
) = Row(
    modifier = modifier.horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    val categories = listOf(PlaceCategory.HOME, PlaceCategory.WORK, PlaceCategory.UNCATEGORIZED)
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
    }
