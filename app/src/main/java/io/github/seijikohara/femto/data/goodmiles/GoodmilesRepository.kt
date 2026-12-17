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
            resolver.query(SNAPSHOT_URI, null, null, null, null)?.use { cursor ->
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

    companion object {
        const val PACKAGE_NAME = "apincer.android.dashboard"
        private val SNAPSHOT_URI = "content://apincer.android.dashboard.telemetry/v1/snapshot".toUri()
    }
}
