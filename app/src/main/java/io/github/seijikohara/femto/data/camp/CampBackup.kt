package io.github.seijikohara.femto.data.camp

import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.location.isRealCoordinate
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceIcon
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.data.places.capPlaceName
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.io.InputStream

private const val CAMP_BACKUP_FORMAT = "goodmiles-cabin-camp-backup"
private const val LEGACY_CAMP_BACKUP_FORMAT = "femto-camp-backup"
private const val CAMP_BACKUP_VERSION = 1
private const val MAX_BACKUP_BYTES = 2 * 1024 * 1024
private const val MAX_ITEMS = 1_000

@Serializable
internal data class CampBackupSpot(
    val label: String,
    val name: String? = null,
    val category: PlaceCategory = PlaceCategory.CAMPSITE,
    val icon: PlaceIcon? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val query: String? = null,
)

@Serializable
internal data class CampBackup(
    val format: String = CAMP_BACKUP_FORMAT,
    val version: Int = CAMP_BACKUP_VERSION,
    val links: List<CampLink> = emptyList(),
    val checklist: List<String>? = null,
    val devices: List<CampDevice> = emptyList(),
    val levelZero: CampLevelZero = CampLevelZero(),
    val spots: List<CampBackupSpot> = emptyList(),
)

internal fun SavedPlace.toBackupSpot(): CampBackupSpot =
    when (val target = target) {
        is PlaceTarget.Point -> {
            CampBackupSpot(
                label = label,
                name = name,
                category = category,
                icon = icon,
                latitude = target.latitude,
                longitude = target.longitude,
            )
        }

        is PlaceTarget.Query -> {
            CampBackupSpot(
                label = label,
                name = name,
                category = category,
                icon = icon,
                query = target.text,
            )
        }
    }

internal fun CampBackupSpot.targetOrNull(): PlaceTarget? =
    when {
        latitude != null && longitude != null && isRealCoordinate(latitude, longitude) -> {
            PlaceTarget.Point(latitude, longitude)
        }

        !query.isNullOrBlank() -> {
            PlaceTarget.Query(query.trim())
        }

        else -> {
            null
        }
    }

internal fun encodeCampBackup(backup: CampBackup): ByteArray =
    LenientJson.encodeToString(validateCampBackup(backup)).toByteArray(Charsets.UTF_8)

internal fun decodeCampBackup(input: InputStream): CampBackup {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8_192)
    while (true) {
        val read = input.read(buffer, 0, minOf(buffer.size, MAX_BACKUP_BYTES + 1 - out.size()))
        if (read < 0) break
        out.write(buffer, 0, read)
        require(out.size() <= MAX_BACKUP_BYTES) { "Backup is too large" }
    }
    val text = out.toByteArray().toString(Charsets.UTF_8).removePrefix("\uFEFF")
    val decoded = LenientJson.decodeFromString<CampBackup>(text)
    return validateCampBackup(decoded)
}

private fun validateCampBackup(backup: CampBackup): CampBackup {
    require(
        (backup.format == CAMP_BACKUP_FORMAT || backup.format == LEGACY_CAMP_BACKUP_FORMAT) &&
            backup.version == CAMP_BACKUP_VERSION,
    ) {
        "Unsupported backup format or version"
    }
    require(
        backup.links.size <= MAX_ITEMS &&
            (backup.checklist?.size ?: 0) <= MAX_ITEMS &&
            backup.devices.size <= MAX_ITEMS &&
            backup.spots.size <= MAX_ITEMS,
    ) { "Backup contains too many entries" }
    require(backup.levelZero.pitchDeg.isFinite() && backup.levelZero.rollDeg.isFinite()) {
        "Invalid level offset"
    }
    val links =
        backup.links.map { link ->
            require(campLinkUrlOrNull(link.url) == link.url) { "Invalid camp link URL" }
            link.copy(name = capPlaceName(link.name.trim()))
        }
    val checklist = backup.checklist
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.distinct()
    val devices = backup.devices.distinctBy { it.address }
    val spots =
        backup.spots.map { spot ->
            require(spot.targetOrNull() != null) { "Invalid camp spot target" }
            spot.copy(
                label = capPlaceName(spot.label.trim()),
                name = spot.name
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(::capPlaceName),
            )
        }
    return backup.copy(links = links, checklist = checklist, devices = devices, spots = spots)
}
