package io.github.seijikohara.femto.data.places

import kotlinx.serialization.Serializable

@Serializable
internal enum class PlaceCategory {
    UNCATEGORIZED,
    HOME,
    WORK,
    CAMPSITE,
    FREE_OVERNIGHT,
    WATER,
    TOILET,
    DUMP_POINT,
    COOKING_GAS,
    LAUNDRY,
    ;

    val defaultIcon: PlaceIcon
        get() = when (this) {
            UNCATEGORIZED -> PlaceIcon.MAP_PIN
            HOME -> PlaceIcon.HOME
            WORK -> PlaceIcon.BRIEFCASE
            CAMPSITE -> PlaceIcon.TENT
            FREE_OVERNIGHT -> PlaceIcon.MOON
            WATER -> PlaceIcon.DROPLETS
            TOILET -> PlaceIcon.PERSON
            DUMP_POINT -> PlaceIcon.RECYCLE
            COOKING_GAS -> PlaceIcon.FLAME
            LAUNDRY -> PlaceIcon.WASHING_MACHINE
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
    TENT,
    MOON,
    DROPLETS,
    PERSON,
    RECYCLE,
    FLAME,
    WASHING_MACHINE,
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
