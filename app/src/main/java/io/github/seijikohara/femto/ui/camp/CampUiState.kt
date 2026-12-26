package io.github.seijikohara.femto.ui.camp

import android.location.Location
import androidx.compose.runtime.Immutable
import io.github.seijikohara.femto.data.camp.CampLink
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace

/** What the camp panel shows of the user's own: links, spots and the leaving checklist. */
@Immutable
internal data class CampUiState(
    val links: List<CampLink> = emptyList(),
    val spots: List<SavedPlace> = emptyList(),
    // Null while the user has not changed the built-in checklist, which the panel words in the app's language.
    val checklist: List<String>? = null,
    val ticked: Set<String> = emptySet(),
    val editing: Boolean = false,
)

internal sealed interface CampAction {
    /** The panel opened with the van at [here]. */
    data class Opened(
        val here: PlaceTarget.Point?,
    ) : CampAction

    data class Tick(
        val item: String,
        val here: PlaceTarget.Point?,
    ) : CampAction

    data object ClearTicks : CampAction

    data class SetEditing(
        val editing: Boolean,
    ) : CampAction

    /** Store a link; [id] is null for a new one. */
    data class SaveLink(
        val id: Long?,
        val name: String,
        val url: String,
    ) : CampAction

    data class DeleteLink(
        val id: Long,
    ) : CampAction

    data class SetChecklist(
        val items: List<String>,
    ) : CampAction
}

private val CampCategories =
    setOf(
        PlaceCategory.CAMPSITE,
        PlaceCategory.FREE_OVERNIGHT,
        PlaceCategory.WATER,
        PlaceCategory.TOILET,
        PlaceCategory.DUMP_POINT,
        PlaceCategory.COOKING_GAS,
        PlaceCategory.LAUNDRY,
    )

internal fun List<SavedPlace>.campSpots(): List<SavedPlace> = filter { it.category in CampCategories }

/** A camp spot and how far it is, null for a place saved as a search text or while the position is unknown. */
internal data class NearbySpot(
    val place: SavedPlace,
    val distanceMeters: Double?,
)

/** Order the spots nearest [here] first; those without a distance follow in the order they were saved. */
internal fun List<SavedPlace>.nearestFirst(here: PlaceTarget.Point?): List<NearbySpot> =
    map { place ->
        val point = place.target as? PlaceTarget.Point
        NearbySpot(place, if (here == null || point == null) null else here.distanceTo(point))
    }.sortedBy { it.distanceMeters ?: Double.MAX_VALUE }

internal fun PlaceTarget.Point.distanceTo(other: PlaceTarget.Point): Double =
    FloatArray(1)
        .also { Location.distanceBetween(latitude, longitude, other.latitude, other.longitude, it) }
        .first()
        .toDouble()
