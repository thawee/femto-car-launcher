package io.github.seijikohara.femto.data.goodmiles

import android.content.ContentResolver
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

internal enum class GoodmilesConnection { INACTIVE, CONNECTING, CONNECTED, LOST }

internal data class GoodmilesSnapshot(
    val connection: GoodmilesConnection,
    val coolantC: Int?,
    val atfC: Int?,
)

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

    private fun readSnapshot(): GoodmilesSnapshot? =
        try {
            // No cursor means Android could not start Goodmiles in the background, as some head units forbid. The
            // card then stays, because a tap on it is what starts the app.
            val answer = resolver.query(SNAPSHOT_URI, null, null, null, null) ?: return notRunningOrNull()
            answer.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val connection =
                    when (cursor.getString(cursor.getColumnIndexOrThrow("connection"))) {
                        "inactive" -> GoodmilesConnection.INACTIVE
                        "connecting" -> GoodmilesConnection.CONNECTING
                        "connected" -> GoodmilesConnection.CONNECTED
                        "lost" -> GoodmilesConnection.LOST
                        else -> return null
                    }
                val coolant = cursor.getColumnIndexOrThrow("coolant_c")
                val atf = cursor.getColumnIndexOrThrow("atf_c")
                val connected = connection == GoodmilesConnection.CONNECTED
                GoodmilesSnapshot(
                    connection = connection,
                    coolantC = if (connected && !cursor.isNull(coolant)) cursor.getInt(coolant) else null,
                    atfC = if (connected && !cursor.isNull(atf)) cursor.getInt(atf) else null,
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

    companion object {
        const val PACKAGE_NAME = "apincer.android.dashboard"
        const val ACTION_SHOW_STRIP = "apincer.android.dashboard.action.SHOW_STRIP"
        internal const val METHOD_LAUNCHER_FOREGROUND = "launcher_foreground"
        internal val SNAPSHOT_URI = "content://apincer.android.dashboard.telemetry/v1/snapshot".toUri()
    }
}

/** Tells Goodmiles whether Femto is currently in front so its floating dial can step aside when configured. */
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
