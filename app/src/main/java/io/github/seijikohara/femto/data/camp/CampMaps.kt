package io.github.seijikohara.femto.data.camp

import android.util.Log
import io.github.seijikohara.femto.data.common.HttpClients
import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.common.ProcessSingleton
import io.github.seijikohara.femto.data.common.writeAtomically
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

private const val TAG = "CampMaps"
private const val CAMP_MAPS_DIR = "camp_maps"

/** The age at which a map is read again whenever the launcher finds itself online. */
internal val CAMP_MAP_DAILY = 1.days

/** The age at which opening the camp panel reads a map again. */
internal val CAMP_MAP_ON_OPEN = 10.minutes

internal enum class CampMapProblem { NOT_PUBLIC, UNREACHABLE }

/** What is known of a map: its places as last read, and why the latest read brought nothing. Neither while waiting. */
internal data class CampMapStatus(
    val map: CampMap? = null,
    val problem: CampMapProblem? = null,
)

/** The maps behind the camp links, by map id. */
internal interface CampMapSource {
    val maps: StateFlow<Map<String, CampMapStatus>>

    /** Read every linked map older than [maxAge], and drop the maps no link leads to any more. */
    fun refresh(maxAge: Duration)
}

/**
 * Keeps the places of the linked My Maps maps in [dir], so they show without internet, and replaces a map's places
 * whole when a newer read succeeds. A failed read keeps the last places. The user's own saved places live in another
 * store, which nothing here writes.
 */
internal class CampMaps(
    private val dir: File,
    private val links: Flow<List<CampLink>>,
    private val read: suspend (id: String) -> CampMapResult,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : CampMapSource {
    private val statuses = MutableStateFlow(emptyMap<String, CampMapStatus>())
    private val running = Mutex()

    override val maps: StateFlow<Map<String, CampMapStatus>> = statuses.asStateFlow()

    override fun refresh(maxAge: Duration) {
        scope.launch {
            // One at a time: a second request then finds the maps fresh.
            running.withLock {
                val ids = links.first().mapNotNull { campMapIdOrNull(it.url) }.distinct()
                (statuses.value.keys - ids.toSet()).forEach { id ->
                    fileOf(id).delete()
                    statuses.update { it - id }
                }
                // All the kept maps show before the first request, which can wait on a slow connection.
                ids.filterNot { it in statuses.value }.forEach { id -> publish(id, CampMapStatus(keptOrNull(id))) }
                ids.filter { isOlderThan(maxAge, it) }.forEach { id -> readAgain(id) }
            }
        }
    }

    // A clock set back leaves a map dated in the future; that one is read again too.
    private fun isOlderThan(
        maxAge: Duration,
        id: String,
    ): Boolean =
        statuses.value[id]
            ?.map
            ?.let { nowMs() - it.readAtMs !in 0..<maxAge.inWholeMilliseconds }
            ?: true

    private suspend fun readAgain(id: String) {
        val kept = statuses.value[id]?.map
        when (val result = read(id)) {
            is CampMapResult.Read -> {
                publish(id, CampMapStatus(result.map))
                if (!writeAtomically(fileOf(id), LenientJson.encodeToString(result.map).toByteArray())) {
                    Log.w(TAG, "map not kept")
                }
            }

            CampMapResult.NotPublic -> {
                publish(id, CampMapStatus(kept, CampMapProblem.NOT_PUBLIC))
            }

            CampMapResult.Failed -> {
                publish(id, CampMapStatus(kept, CampMapProblem.UNREACHABLE))
            }
        }
    }

    private fun publish(
        id: String,
        status: CampMapStatus,
    ) = statuses.update { it + (id to status) }

    private fun keptOrNull(id: String): CampMap? =
        fileOf(id).takeIf { it.isFile }?.let { file ->
            runCatching { LenientJson.decodeFromString<CampMap>(file.readText()) }
                .onFailure { Log.w(TAG, "kept map unreadable: ${it.javaClass.simpleName}") }
                .getOrNull()
        }

    // The id holds letters, digits, dots, dashes and underscores only, ten or more (campMapIdOrNull).
    private fun fileOf(id: String): File = File(dir, "$id.json")

    companion object {
        /** The process's maps. They lie outside backup: they can be read again, and say where the user goes. */
        val shared =
            ProcessSingleton { app ->
                CampMaps(
                    dir = File(app.noBackupFilesDir, CAMP_MAPS_DIR),
                    links = CampPreferences(app).links,
                    read = CampMapApi(HttpClients.download)::read,
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                )
            }
    }
}
