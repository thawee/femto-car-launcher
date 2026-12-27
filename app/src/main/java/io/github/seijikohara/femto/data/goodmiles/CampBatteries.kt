package io.github.seijikohara.femto.data.goodmiles

import android.content.ContentResolver
import android.database.Cursor
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

internal enum class CampBatteryState { CONNECTING, CONNECTED, LOST, PAUSED }

internal enum class CampBatteryWarning { LOW, HOT, FAULT }

/** A camping battery as Goodmiles reads it. The readings are null unless [state] is [CampBatteryState.CONNECTED]. */
internal data class CampBattery(
    val name: String,
    val state: CampBatteryState,
    val chargePercent: Int? = null,
    /** Positive while charging, negative while in use. */
    val powerWatts: Int? = null,
    val voltageMillivolts: Int? = null,
    val temperatureC: Double? = null,
    val minutesLeft: Int? = null,
    val minutesToFull: Int? = null,
    val warning: CampBatteryWarning? = null,
)

private val BatteriesUri = "content://apincer.android.dashboard.telemetry/v1/batteries".toUri()
private const val POLL_MS = 5_000L

/** The batteries added in Goodmiles; empty without Goodmiles, or with a version that reads none. */
internal fun campBatteries(resolver: ContentResolver): Flow<List<CampBattery>> =
    flow {
        while (true) {
            emit(readBatteries(resolver))
            delay(POLL_MS)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

private fun readBatteries(resolver: ContentResolver): List<CampBattery> =
    try {
        resolver
            .query(BatteriesUri, null, null, null, null)
            ?.use { cursor -> buildList { while (cursor.moveToNext()) cursor.batteryOrNull()?.let(::add) } }
            .orEmpty()
    } catch (_: IllegalArgumentException) {
        // A build without this address or one of its columns.
        emptyList()
    } catch (_: SecurityException) {
        emptyList()
    }

private fun Cursor.batteryOrNull(): CampBattery? {
    val state = enumOrNull<CampBatteryState>("state") ?: return null
    return CampBattery(
        name = textOrNull("name").orEmpty(),
        state = state,
        chargePercent = textOrNull("charge_pct")?.toIntOrNull(),
        powerWatts = textOrNull("power_w")?.toIntOrNull(),
        voltageMillivolts = textOrNull("voltage_mv")?.toIntOrNull(),
        temperatureC = textOrNull("temperature_c")?.toDoubleOrNull(),
        minutesLeft = textOrNull("minutes_left")?.toIntOrNull(),
        minutesToFull = textOrNull("minutes_to_full")?.toIntOrNull(),
        warning = enumOrNull<CampBatteryWarning>("warning"),
    )
}

private fun Cursor.textOrNull(column: String): String? = getString(getColumnIndexOrThrow(column))

private inline fun <reified T : Enum<T>> Cursor.enumOrNull(column: String): T? =
    textOrNull(column)?.let { word -> enumValues<T>().firstOrNull { it.name.equals(word, ignoreCase = true) } }
