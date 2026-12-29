package io.github.seijikohara.femto.ui.camp

import android.location.Location
import androidx.compose.runtime.Immutable
import io.github.seijikohara.femto.data.camp.CampBackup
import io.github.seijikohara.femto.data.camp.CampLevelZero
import io.github.seijikohara.femto.data.camp.CampLink
import io.github.seijikohara.femto.data.camp.CampMapPlace
import io.github.seijikohara.femto.data.camp.CampMapStatus
import io.github.seijikohara.femto.data.camp.campMapIdOrNull
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.data.devices.DeviceProblem
import io.github.seijikohara.femto.data.devices.NearbyDevice
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.data.weather.WeatherSnapshot

/** What the camp panel shows of the user's own: links, spots and the leaving checklist. */
@Immutable
internal data class CampUiState(
    val links: List<CampLink> = emptyList(),
    // By map id, for the links that open a My Maps map.
    val maps: Map<String, CampMapStatus> = emptyMap(),
    val spots: List<SavedPlace> = emptyList(),
    val devices: CampDevicesUiState = CampDevicesUiState(),
    // Null while the user has not changed the built-in checklist, which the panel words in the app's language.
    val checklist: List<String>? = null,
    val ticked: Set<String> = emptySet(),
    val editing: Boolean = false,
    val levelZero: CampLevelZero = CampLevelZero(),
    val selectedWeatherSpotId: Long? = null,
    val spotWeather: WeatherSnapshot? = null,
    val spotWeatherLoading: Boolean = false,
)

/** The batteries and fridges of the panel, and the search for another one. */
@Immutable
internal data class CampDevicesUiState(
    val views: List<CampDeviceView> = emptyList(),
    // The same devices with their limits; empty while the views come from Goodmiles.
    val added: List<CampDevice> = emptyList(),
    val paused: Boolean = false,
    // Null while the user is not adding a device.
    val search: DeviceSearch? = null,
)

/** One step of adding a device: looking around, then finding out what the picked one is. */
@Immutable
internal data class DeviceSearch(
    val nearby: List<NearbyDevice> = emptyList(),
    // The picked device while it is being asked what it is.
    val checking: NearbyDevice? = null,
    val problem: DeviceProblem? = null,
    // The answer, ready to be named and added.
    val identified: CampDevice? = null,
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

    /** Look for devices nearby, again after a problem or a grant. */
    data object SearchDevices : CampAction

    data class PickDevice(
        val device: NearbyDevice,
    ) : CampAction

    data object CloseDeviceSearch : CampAction

    data class SaveDevice(
        val device: CampDevice,
    ) : CampAction

    data class DeleteDevice(
        val address: String,
    ) : CampAction

    data class PauseDevices(
        val paused: Boolean,
    ) : CampAction

    data class SetChecklist(
        val items: List<String>,
    ) : CampAction

    data class SetLevelZero(
        val zero: CampLevelZero,
    ) : CampAction

    /** Choose a saved camp spot to show its tonight forecast, or null to show weather here. */
    data class SelectWeatherSpot(
        val placeId: Long?,
    ) : CampAction

    data class ImportPlaces(
        val places: List<CampMapPlace>,
    ) : CampAction

    data class RestoreBackup(
        val backup: CampBackup,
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

/** The state of the My Maps map this link opens, or null for any other link. */
internal fun CampUiState.mapOf(link: CampLink): CampMapStatus? =
    campMapIdOrNull(link.url)?.let { maps[it] ?: CampMapStatus() }

/** A place on one of the linked maps; [mapName] says which. */
internal data class NearbyMapPlace(
    val place: CampMapPlace,
    val mapName: String,
    val distanceMeters: Double?,
) {
    val target: PlaceTarget.Point get() = PlaceTarget.Point(place.latitude, place.longitude)
}

/** The [count] places of the linked maps nearest [here], or the maps' first places while the position is unknown. */
internal fun CampUiState.nearestMapPlaces(
    here: PlaceTarget.Point?,
    count: Int,
): List<NearbyMapPlace> =
    links
        .mapNotNull { link -> mapOf(link)?.map?.let { map -> link.name.ifBlank { map.name } to map } }
        .distinctBy { (_, map) -> map }
        .flatMap { (name, map) ->
            map.places.map { place ->
                NearbyMapPlace(
                    place = place,
                    mapName = name,
                    distanceMeters = here?.distanceTo(PlaceTarget.Point(place.latitude, place.longitude)),
                )
            }
        }.sortedBy { it.distanceMeters ?: Double.MAX_VALUE }
        .take(count)

internal fun PlaceTarget.Point.distanceTo(other: PlaceTarget.Point): Double =
    FloatArray(1)
        .also { Location.distanceBetween(latitude, longitude, other.latitude, other.longitude, it) }
        .first()
        .toDouble()
