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

internal enum class GoodmilesConnection { INACTIVE, CONNECTING, CONNECTED, LOST }

internal data class GoodmilesHealth(
    val connection: GoodmilesConnection,
    val firstDrawMs: Int?,
    val heapUsedKb: Int?,
    val heapLimitKb: Int?,
    val crashes: Int?,
    val reconnects: Int?,
    val lastReconnectMs: Int?,
    val engineAlert: Boolean?,
    val faultCodeCount: Int?,
)

internal data class GoodmilesSnapshot(
    val connection: GoodmilesConnection,
    val coolantC: Int?,
    val atfC: Int?,
    val rpm: Int? = null,
    val speedKmh: Int? = null,
    val batteryV: Double? = null,
    val boostKpa: Int? = null,
    val loadPct: Int? = null,
    val intakeC: Int? = null,
    val milOn: Boolean = false,
    val dtcCodes: List<String> = emptyList(),
    val odometerKm: Int? = null,
    val rangeKm: Int? = null,
    val nextService: String? = null,
    val nextServiceOverdue: Boolean = false,
    val carName: String? = null,
    val fuelRailMpa: Double? = null,
    val expiringPaper: String? = null,
    val continuousDriveMin: Int? = null,
    val breakDue: Boolean = false,
) {
    val hasRichDetails: Boolean
        get() =
            connection == GoodmilesConnection.CONNECTED ||
                odometerKm != null ||
                rangeKm != null ||
                nextService != null ||
                expiringPaper != null ||
                breakDue ||
                dtcCodes.isNotEmpty()
}

internal class GoodmilesRepository(
    private val resolver: ContentResolver,
    private val isInstalled: () -> Boolean,
) {
    // Goodmiles checks its readings against the boot clock on each query, including when the ECU stops updating.
    val snapshots: Flow<GoodmilesSnapshot?> =
        flow {
            while (true) {
                emit(readSnapshot())
                delay(1_000)
            }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private fun Cursor.connection(): GoodmilesConnection? =
        when (getString(getColumnIndexOrThrow("connection"))) {
            "inactive" -> GoodmilesConnection.INACTIVE
            "connecting" -> GoodmilesConnection.CONNECTING
            "connected" -> GoodmilesConnection.CONNECTED
            "lost" -> GoodmilesConnection.LOST
            else -> null
        }

    // Heap samples change constantly. Keep them out of the one-second dashboard flow.
    fun readHealth(): GoodmilesHealth? =
        try {
            resolver.query(SNAPSHOT_URI, null, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val connection = cursor.connection() ?: return null
                val live = connection == GoodmilesConnection.CONNECTED
                val hasCodes = cursor.getColumnIndex("dtc_codes") >= 0
                GoodmilesHealth(
                    connection,
                    cursor.optionalInt("pilot_first_draw_ms"),
                    cursor.optionalInt("pilot_heap_used_kb"),
                    cursor.optionalInt("pilot_heap_limit_kb"),
                    cursor.optionalInt("pilot_crash_count_7d"),
                    cursor.optionalInt("pilot_obd_reconnects"),
                    cursor.optionalInt("pilot_obd_last_reconnect_ms"),
                    engineAlert = if (live) cursor.optionalInt("mil_on")?.let { it != 0 } else null,
                    faultCodeCount = if (live && hasCodes) cursor.faultCodes().size else null,
                )
            }
        } catch (_: RuntimeException) {
            // An older or inaccessible provider must not hide the local health report.
            null
        }

    private fun readSnapshot(): GoodmilesSnapshot? =
        try {
            // No cursor means Android could not start Goodmiles in the background, as some head units forbid. The
            // card then stays, because a tap on it is what starts the app.
            val answer = resolver.query(SNAPSHOT_URI, null, null, null, null) ?: return notRunningOrNull()
            answer.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val connection = cursor.connection() ?: return null
                val coolant = cursor.getColumnIndexOrThrow("coolant_c")
                val atf = cursor.getColumnIndexOrThrow("atf_c")
                val connected = connection == GoodmilesConnection.CONNECTED
                GoodmilesSnapshot(
                    connection = connection,
                    coolantC = if (connected && !cursor.isNull(coolant)) cursor.getInt(coolant) else null,
                    atfC = if (connected && !cursor.isNull(atf)) cursor.getInt(atf) else null,
                    rpm = if (connected) cursor.optionalInt("rpm") else null,
                    speedKmh = if (connected) cursor.optionalInt("speed_kmh") else null,
                    batteryV = if (connected) cursor.optionalDouble("battery_v") else null,
                    boostKpa = if (connected) cursor.optionalInt("boost_kpa") else null,
                    loadPct = if (connected) cursor.optionalInt("load_pct") else null,
                    intakeC = if (connected) cursor.optionalInt("intake_c") else null,
                    milOn = connected && (cursor.optionalInt("mil_on") ?: 0) != 0,
                    dtcCodes = if (connected) cursor.faultCodes() else emptyList(),
                    odometerKm = cursor.optionalInt("odometer_km"),
                    rangeKm = cursor.optionalInt("range_km"),
                    nextService = cursor.optionalString("next_service"),
                    nextServiceOverdue = (cursor.optionalInt("next_service_overdue") ?: 0) != 0,
                    carName = cursor.optionalString("car_name"),
                    fuelRailMpa = if (connected) cursor.optionalDouble("fuel_rail_mpa") else null,
                    expiringPaper = cursor.optionalString("expiring_paper"),
                    continuousDriveMin = cursor.optionalInt("continuous_drive_min"),
                    breakDue = (cursor.optionalInt("break_due") ?: 0) != 0,
                )
            }
        } catch (_: IllegalArgumentException) {
            // A build without the versioned provider or schema.
            null
        } catch (_: SecurityException) {
            null
        }

    private fun notRunningOrNull(): GoodmilesSnapshot? =
        GoodmilesSnapshot(GoodmilesConnection.INACTIVE, coolantC = null, atfC = null).takeIf { isInstalled() }

    private fun Cursor.faultCodes(): List<String> =
        optionalString("dtc_codes")
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

    private fun Cursor.optionalInt(column: String): Int? {
        val index = getColumnIndex(column)
        return if (index >= 0 && !isNull(index)) getInt(index) else null
    }

    private fun Cursor.optionalDouble(column: String): Double? {
        val index = getColumnIndex(column)
        return if (index >= 0 && !isNull(index)) getDouble(index) else null
    }

    private fun Cursor.optionalString(column: String): String? {
        val index = getColumnIndex(column)
        return if (index >= 0 && !isNull(index)) getString(index)?.takeIf { it.isNotBlank() } else null
    }

    companion object {
        const val PACKAGE_NAME = "apincer.android.dashboard"
        const val ACTION_SHOW_STRIP = "apincer.android.dashboard.action.SHOW_STRIP"
        internal const val METHOD_LAUNCHER_FOREGROUND = "launcher_foreground"
        internal const val METHOD_MAINTENANCE_BACKUP = "maintenance_backup"
        internal const val METHOD_SNOOZE_BREAK = "snooze_break"
        internal const val METHOD_RESET_BREAK = "reset_break"
        internal const val METHOD_APPLY_COMPANION_ENTRIES = "apply_companion_entries"
        internal val SNAPSHOT_URI = "content://apincer.android.dashboard.telemetry/v1/snapshot".toUri()
    }
}

internal fun formatContinuousDrive(minutes: Int): String {
    val safe = minutes.coerceAtLeast(0)
    val hours = safe / 60
    val rem = safe % 60
    return when {
        hours == 0 -> "${rem}m"
        rem == 0 -> "${hours}h"
        else -> "${hours}h ${rem}m"
    }
}

/** Snoozes Goodmiles's continuous-driving coffee break reminder for 30 minutes. */
internal fun snoozeGoodmilesBreak(resolver: ContentResolver) {
    callGoodmilesMethod(resolver, GoodmilesRepository.METHOD_SNOOZE_BREAK)
}

/** Resets Goodmiles's continuous-driving coffee break timer when the driver takes a break. */
internal fun resetGoodmilesBreak(resolver: ContentResolver) {
    callGoodmilesMethod(resolver, GoodmilesRepository.METHOD_RESET_BREAK)
}

private fun callGoodmilesMethod(
    resolver: ContentResolver,
    method: String,
    arg: String? = null,
) {
    try {
        resolver.call(GoodmilesRepository.SNAPSHOT_URI, method, arg, null)
    } catch (_: IllegalArgumentException) {
        // Older Goodmiles or not installed.
    } catch (_: SecurityException) {
        // Refused by provider.
    }
}

/** Forwards phone-logged fill-ups and service records from Roam to Goodmiles over ContentProvider. */
internal fun applyGoodmilesCompanionEntries(
    resolver: ContentResolver,
    entriesJson: String,
): String? =
    try {
        resolver
            .call(
                GoodmilesRepository.SNAPSHOT_URI,
                GoodmilesRepository.METHOD_APPLY_COMPANION_ENTRIES,
                entriesJson,
                null,
            )?.getString("message")
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: SecurityException) {
        null
    }

/** Reads Goodmiles's full Maintenance & Vehicle Papers JSON backup over ContentProvider for 1-tap phone Wi-Fi sync. */
internal fun readGoodmilesMaintenanceBackup(resolver: ContentResolver): ByteArray? =
    try {
        resolver
            .call(
                GoodmilesRepository.SNAPSHOT_URI,
                GoodmilesRepository.METHOD_MAINTENANCE_BACKUP,
                null,
                null,
            )?.getByteArray("json")
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: SecurityException) {
        null
    }

/** Tells Goodmiles whether Goodmiles Cabin is currently in front so its floating dial can step aside when configured. */
internal fun notifyGoodmilesLauncherForeground(
    resolver: ContentResolver,
    inFront: Boolean,
) {
    try {
        resolver.call(
            GoodmilesRepository.SNAPSHOT_URI,
            GoodmilesRepository.METHOD_LAUNCHER_FOREGROUND,
            inFront.toString(),
            null,
        )
    } catch (_: IllegalArgumentException) {
        // Older Goodmiles or not installed.
    } catch (_: SecurityException) {
        // Refused by provider.
    }
}
