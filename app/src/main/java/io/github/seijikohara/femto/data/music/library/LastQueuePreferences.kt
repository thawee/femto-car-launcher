package io.github.seijikohara.femto.data.music.library

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.common.catchIoAsDefaults
import io.github.seijikohara.femto.data.common.editOrLog
import io.github.seijikohara.femto.data.common.resetOnCorruption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private const val TAG = "LastQueuePreferences"

/** Where the library player stopped: enough to find the folder on its server again and go on from the same place. */
@Serializable
internal data class LastQueue(
    val serverId: String,
    val serverName: String,
    val folderId: String,
    val trackId: String,
    val title: String,
    val artist: String? = null,
    val positionMs: Long = 0L,
    val shuffle: Boolean = false,
)

/** Where [LastQueue] is kept between runs; tests substitute an in-memory fake. */
internal interface LastQueueStore {
    val last: Flow<LastQueue?>

    suspend fun save(queue: LastQueue)
}

/** The DataStore file name, which the data-extraction rules exclude by name. */
internal const val LAST_QUEUE_STORE_NAME = "music_library_queue"

private val Context.lastQueueDataStore: DataStore<Preferences> by preferencesDataStore(
    name = LAST_QUEUE_STORE_NAME,
    corruptionHandler = resetOnCorruption(TAG),
)

private val LastQueueKey = stringPreferencesKey("last_queue")

/** DataStore-backed [LastQueueStore]. What someone listens to is personal data: it stays on the device and unlogged. */
internal class LastQueuePreferences(
    private val context: Context,
) : LastQueueStore {
    override val last: Flow<LastQueue?> =
        context.lastQueueDataStore.data
            .catchIoAsDefaults(TAG)
            .map { prefs ->
                prefs[LastQueueKey]?.let { runCatching { LenientJson.decodeFromString<LastQueue>(it) }.getOrNull() }
            }.distinctUntilChanged()

    override suspend fun save(queue: LastQueue) {
        context.lastQueueDataStore.editOrLog(TAG) { it[LastQueueKey] = LenientJson.encodeToString(queue) }
    }
}
