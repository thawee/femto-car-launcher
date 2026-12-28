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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Tent
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.camp.CampLink
import io.github.seijikohara.femto.data.camp.CampMapProblem
import io.github.seijikohara.femto.data.camp.CampMapStatus
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.ui.camp.CampAction
import io.github.seijikohara.femto.ui.camp.CampLinks
import io.github.seijikohara.femto.ui.camp.CampUiState
import io.github.seijikohara.femto.ui.camp.mapOf
import io.github.seijikohara.femto.ui.camp.nearestFirst
import io.github.seijikohara.femto.ui.camp.nearestMapPlaces
import io.github.seijikohara.femto.ui.common.imageVector
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.distanceLabel
import io.github.seijikohara.femto.ui.locale.odometerText
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlin.math.roundToInt

// The nearest spots answer "where is water"; the rest are one tap away in the destination panel.
private const val SPOT_ROWS = 2

// The user's own spots and the linked maps' places share this many rows, so both show without scrolling.
private const val PLACE_ROWS = 3

// A parked receiver drifts by metres; to about 100 m the nearest places are the same, and thousands are not sorted anew.
private const val DRIFT_STEPS_PER_DEGREE = 1_000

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
                                label = uiState.titleOf(link),
                                detail = uiState.mapOf(link)?.summary(),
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
                            detail = spot.distanceMeters?.let { distanceText(it, speedUnit) },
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
        val spotRows = ceilDiv(uiState.spots.size, columns).coerceAtMost(SPOT_ROWS)
        MapPlaces(
            uiState = uiState,
            here = here,
            columns = columns,
            rows = PLACE_ROWS - spotRows,
            speedUnit = speedUnit,
            onNavigate = links.onNavigate,
        )
    }
}

// The linked maps' nearest places; nothing while no map has any. The link's own button opens the whole map.
@Composable
private fun MapPlaces(
    uiState: CampUiState,
    here: PlaceTarget.Point?,
    columns: Int,
    rows: Int,
    speedUnit: SpeedUnit,
    onNavigate: (target: PlaceTarget, label: String) -> Unit,
) {
    val spot = here?.withoutDrift()
    val nearest =
        remember(uiState.links, uiState.maps, spot, columns, rows) { uiState.nearestMapPlaces(spot, columns * rows) }
    if (nearest.isEmpty()) return
    val severalMaps = nearest.distinctBy { it.mapName }.size > 1
    Column(verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
        CampSectionTitle(text = stringResource(R.string.camp_map_spots))
        ButtonGrid(
            nearest.map<_, @Composable (Modifier) -> Unit> { found ->
                { cell ->
                    val title = found.place.name.ifBlank { found.mapName }
                    CampButton(
                        icon = Lucide.MapPin,
                        label = title,
                        detail =
                            listOfNotNull(
                                found.distanceMeters?.let { distanceText(it, speedUnit) },
                                found.mapName.takeIf { severalMaps },
                            ).joinToString(" · ").ifEmpty { null },
                        onClick = { onNavigate(found.target, title) },
                        modifier = cell,
                    )
                }
            },
            columns,
        )
    }
}

@Composable
private fun distanceText(
    meters: Double,
    speedUnit: SpeedUnit,
): String = "${speedUnit.odometerText(meters)} ${speedUnit.distanceLabel()}"

// A shared link can come without a name: a map then goes by its own.
@Composable
private fun CampUiState.titleOf(link: CampLink): String =
    link.name.ifBlank { mapOf(link)?.map?.name.orEmpty() }.ifBlank { stringResource(R.string.camp_link_unnamed) }

// The problem comes first: the places of a map that is no longer public stay, but no longer change. A map without
// internet says so only when it has never been read.
@Composable
private fun CampMapStatus.summary(): String =
    when {
        problem == CampMapProblem.NOT_PUBLIC -> stringResource(R.string.camp_map_not_public)
        map != null -> pluralStringResource(R.plurals.camp_map_count, map.places.size, map.places.size)
        problem == CampMapProblem.UNREACHABLE -> stringResource(R.string.camp_map_unreachable)
        else -> stringResource(R.string.camp_map_reading)
    }

private fun PlaceTarget.Point.withoutDrift(): PlaceTarget.Point =
    PlaceTarget.Point(
        latitude = (latitude * DRIFT_STEPS_PER_DEGREE).roundToInt() / DRIFT_STEPS_PER_DEGREE.toDouble(),
        longitude = (longitude * DRIFT_STEPS_PER_DEGREE).roundToInt() / DRIFT_STEPS_PER_DEGREE.toDouble(),
    )

private fun ceilDiv(
    count: Int,
    size: Int,
): Int = (count + size - 1) / size

// Rows of equal cells, so the buttons keep their places as names change length.
@Composable
internal fun ButtonGrid(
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
