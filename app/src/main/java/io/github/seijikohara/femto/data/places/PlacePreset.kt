package io.github.seijikohara.femto.data.places

import kotlinx.serialization.Serializable

@Serializable
internal enum class PlaceCategory {
    UNCATEGORIZED,
    HOME,
    WORK,
    ;

    val defaultIcon: PlaceIcon
        get() = when (this) {
            UNCATEGORIZED -> PlaceIcon.MAP_PIN
            HOME -> PlaceIcon.HOME
            WORK -> PlaceIcon.BRIEFCASE
        }
}

@Serializable
internal enum class PlaceIcon {
    MAP_PIN,
    HOME,
    BRIEFCASE,
    STAR,
    HEART,
    SHOPPING_BAG,
    COFFEE,
}

internal fun List<SavedPlace>.dashboardPins(): List<SavedPlace> =
    filter { it.dashboardOrder != null }.sortedWith(compareBy<SavedPlace> { it.dashboardOrder }.thenBy { it.id })

/** Pin order is independent of the insertion order used by the destination panel. */
internal fun List<SavedPlace>.withPreset(
    id: Long,
    name: String?,
    category: PlaceCategory,
    icon: PlaceIcon?,
    pinned: Boolean,
    moveToFirst: Boolean,
): List<SavedPlace> {
    if (none { it.id == id }) return this
    val pins = dashboardPins().map { it.id }.toMutableList()
    when {
        !pinned -> {
            pins.remove(id)
        }

        moveToFirst -> {
            pins.remove(id)
            pins.add(0, id)
        }

        id !in pins -> {
            pins.add(id)
        }
    }
    val order = pins.withIndex().associate { it.value to it.index.toLong() }
    return map { place ->
        val position = order[place.id]
        if (place.id == id) {
            place.copy(
                name = placeNameOrNull(name, place.label),
                category = category,
                icon = icon,
                dashboardOrder = position,
            )
        } else {
            place.copy(dashboardOrder = position)
        }
    }
}
