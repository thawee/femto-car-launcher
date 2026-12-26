package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Tent
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.camp.CampLink
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.ui.camp.CampAction
import io.github.seijikohara.femto.ui.camp.CampLinks
import io.github.seijikohara.femto.ui.camp.CampUiState
import io.github.seijikohara.femto.ui.camp.nearestFirst
import io.github.seijikohara.femto.ui.common.imageVector
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.distanceLabel
import io.github.seijikohara.femto.ui.locale.odometerText
import io.github.seijikohara.femto.ui.theme.FemtoDimens

// The nearest spots answer "where is water"; the rest are one tap away in the destination panel.
private const val SPOT_ROWS = 2

/** Ways to find a place (a maps search and the user's links) and the nearest saved camp spots, [columns] to a row. */
@Composable
internal fun CampPlaces(
    uiState: CampUiState,
    here: PlaceTarget.Point?,
    columns: Int,
    speedUnit: SpeedUnit,
    links: CampLinks,
    onAction: (CampAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The link in the dialog; one with id 0 is new.
    var edited by remember { mutableStateOf<CampLink?>(null) }
    edited?.let { link ->
        val id = link.id.takeIf { it != 0L }
        CampLinkDialog(
            link = link,
            onSave = { name, url -> onAction(CampAction.SaveLink(id, name, url)) },
            onDelete = id?.let { { onAction(CampAction.DeleteLink(it)) } },
            onDismiss = { edited = null },
        )
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(FemtoDimens.GridGutter)) {
        Column(verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
            CampSectionTitle(text = stringResource(R.string.camp_find))
            val query = stringResource(R.string.camp_near_me_query)
            val buttons =
                buildList<@Composable (Modifier) -> Unit> {
                    add { cell ->
                        CampButton(
                            icon = Lucide.Tent,
                            label = stringResource(R.string.camp_near_me),
                            onClick = { links.onNavigate(PlaceTarget.Query(query), "") },
                            modifier = cell,
                        )
                    }
                    uiState.links.forEach { link ->
                        add { cell ->
                            CampButton(
                                icon = if (uiState.editing) Lucide.Pencil else Lucide.Globe,
                                label = link.name,
                                onClick = { if (uiState.editing) edited = link else links.onOpenUrl(link.url) },
                                modifier = cell,
                            )
                        }
                    }
                    if (uiState.editing || uiState.links.isEmpty()) {
                        add { cell ->
                            CampButton(
                                icon = Lucide.Plus,
                                label = stringResource(R.string.camp_add_link),
                                onClick = { edited = CampLink(id = 0, name = "", url = "") },
                                modifier = cell,
                            )
                        }
                    }
                }
            ButtonGrid(buttons, columns)
        }
        Column(verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
            CampSectionTitle(text = stringResource(R.string.camp_spots))
            if (uiState.spots.isEmpty()) {
                Text(
                    text = stringResource(R.string.camp_spots_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // The last cell leads to the rest when they do not all fit.
            val cells = columns * SPOT_ROWS
            val all = uiState.spots.size > cells
            val spots =
                uiState.spots.nearestFirst(here).take(if (all) cells - 1 else cells).map<
                    _,
                    @Composable (
                        Modifier,
                    ) -> Unit,
                > { spot ->
                    { cell ->
                        CampButton(
                            icon = spot.place.displayIcon.imageVector,
                            label = spot.place.title,
                            detail =
                                spot.distanceMeters?.let {
                                    "${speedUnit.odometerText(
                                        it,
                                    )} ${speedUnit.distanceLabel()}"
                                },
                            onClick = { links.onNavigate(spot.place.target, spot.place.title) },
                            modifier = cell,
                        )
                    }
                }
            val more: @Composable (Modifier) -> Unit = { cell ->
                CampButton(
                    icon = Lucide.Ellipsis,
                    label = stringResource(R.string.camp_spots_all),
                    onClick = links.onOpenPlaces,
                    modifier = cell,
                )
            }
            ButtonGrid(if (all) spots + more else spots, columns)
        }
    }
}

// Rows of equal cells, so the buttons keep their places as names change length.
@Composable
private fun ButtonGrid(
    buttons: List<@Composable (Modifier) -> Unit>,
    columns: Int,
    modifier: Modifier = Modifier,
) = Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
    buttons.chunked(columns).forEach { row ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
        ) {
            row.forEach { button -> button(Modifier.weight(1f)) }
            repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
        }
    }
}
