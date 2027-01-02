package io.github.seijikohara.femto.data.copilot

import android.content.Context
import android.content.SharedPreferences
import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.location.isRealCoordinate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.IOException
import java.util.UUID
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
internal data class TripStop(
    val id: Long,
    val name: String,
    val dayLabel: String? = null,
    val note: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val url: String? = null,
    val visitedAtMs: Long? = null,
    val visitedByGps: Boolean = false,
    val skipped: Boolean = false,
    val kind: String? = null,
    val campInfo: String? = null,
    val arrival: String? = null,
    val feeBaht: Double? = null,
) {
    val isVisited: Boolean get() = visitedAtMs != null
    val hasCoordinates: Boolean
        get() = latitude != null && longitude != null && isRealCoordinate(latitude, longitude)
}

@Serializable
internal data class TripPlan(
    val title: String = "Road Trip",
    val updatedAtMs: Long = 0L,
    val stops: List<TripStop> = emptyList(),
    val tripId: String = "",
    val revision: Long = 0,
    val packing: List<String> = emptyList(),
    val packed: List<String> = emptyList(),
) {
    val visitedStops: List<TripStop> get() = stops.filter { it.isVisited }
    val pendingStops: List<TripStop> get() = stops.filter { !it.isVisited && !it.skipped }
    val nextStop: TripStop? get() = pendingStops.firstOrNull()
    val tonightCamp: TripStop?
        get() = stops.firstOrNull { it.kind == "camp" && !it.skipped && it.dayLabel == nextStop?.dayLabel }
            ?: pendingStops.firstOrNull { it.kind == "camp" }
            ?: visitedStops.lastOrNull { it.kind == "camp" }
    val upcomingAfterNext: List<TripStop> get() = pendingStops.drop(1)
    val activeTotalCount: Int get() = stops.count { !it.skipped || it.isVisited }
}

@Serializable
internal data class RemoteTripStopUpdate(
    val id: Long,
    val visited: Boolean? = null,
    val skipped: Boolean? = null,
)

/**
 * Pure GPS arrival & distance math for multi-stop road-trip plans:
 * - Marks an unvisited stop as visited when the vehicle arrives within [ARRIVAL_SLOW_RADIUS_M]
 *   and slows below [ARRIVAL_MAX_SPEED_KMH], or passes directly within [ARRIVAL_PASS_RADIUS_M].
 * - Merges incoming phone-edited plans while preserving GPS-recorded visit timestamps when matching stops remain.
 */
internal object TripProgressTracker {
    const val ARRIVAL_SLOW_RADIUS_M = 350.0
    const val ARRIVAL_PASS_RADIUS_M = 120.0
    const val ARRIVAL_MAX_SPEED_KMH = 25f
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun distanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a =
            sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Evaluates current GPS position & speed against [plan], returning an updated plan if any stop was reached. */
    fun onLocationUpdate(
        plan: TripPlan,
        latitude: Double,
        longitude: Double,
        speedKmh: Float,
        nowMs: Long,
    ): TripPlan? {
        if (plan.stops.isEmpty() || !isRealCoordinate(latitude, longitude)) return null
        var changed = false
        val updated =
            plan.stops.map { stop ->
                if (stop.isVisited || stop.skipped || !stop.hasCoordinates) {
                    stop
                } else {
                    val dist = distanceMeters(latitude, longitude, stop.latitude!!, stop.longitude!!)
                    val arrived =
                        dist <= ARRIVAL_PASS_RADIUS_M ||
                            (dist <= ARRIVAL_SLOW_RADIUS_M && speedKmh <= ARRIVAL_MAX_SPEED_KMH)
                    if (arrived) {
                        changed = true
                        stop.copy(visitedAtMs = nowMs, visitedByGps = true)
                    } else {
                        stop
                    }
                }
            }
        return if (changed) plan.copy(updatedAtMs = nowMs, stops = updated) else null
    }

    /**
     * Merges a [remote] plan pushed from Companion with Cabin's [local] plan so stops that Cabin
     * already auto-marked visited via GPS keep their arrival timestamps unless explicitly cleared
     * by a newer edit (`remote.updatedAtMs > local.updatedAtMs` when remote already knew the visit).
     */
    fun mergeIncomingPlan(
        local: TripPlan?,
        remote: TripPlan,
        nowMs: Long = System.currentTimeMillis(),
    ): TripPlan {
        val sameTrip = local != null && (
            (remote.tripId.isNotBlank() && local.tripId == remote.tripId) ||
                (remote.tripId.isBlank() && local.title == remote.title)
        )
        val localById = local
            ?.takeIf { sameTrip }
            ?.stops
            ?.associateBy { it.id }
            .orEmpty()
        val mergedStops =
            remote.stops.map { incoming ->
                val prev = localById[incoming.id]?.takeIf {
                    remote.tripId.isNotBlank() ||
                        (
                            it.name == incoming.name && it.latitude == incoming.latitude &&
                                it.longitude == incoming.longitude
                        )
                }
                if (incoming.visitedAtMs == null && prev?.visitedAtMs != null &&
                    prev.visitedAtMs > remote.updatedAtMs
                ) {
                    incoming.copy(visitedAtMs = prev.visitedAtMs, visitedByGps = prev.visitedByGps)
                } else {
                    incoming
                }
            }
        return remote.copy(
            title = remote.title.trim().ifEmpty { "Road Trip" },
            updatedAtMs = maxOf(remote.updatedAtMs, nowMs),
            stops = mergedStops,
            tripId = remote.tripId.ifBlank { if (sameTrip) local.tripId else "" },
        )
    }
}

/** SharedPreferences-backed reactive store for the active multi-stop Road-Trip Plan. */
internal object TripPlanStore {
    private const val PREFS_NAME = "goodmiles_trip_plan"
    private const val KEY_TRIP_JSON = "active_trip_plan_json"

    @Volatile
    private var prefs: SharedPreferences? = null

    private var revision = 0L

    private val _plan = MutableStateFlow<TripPlan?>(null)
    val plan: StateFlow<TripPlan?> = _plan.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        revision = sp.getLong("revision", 0L)
        val raw = sp.getString(KEY_TRIP_JSON, null)
        if (!raw.isNullOrBlank()) {
            _plan.value = runCatching { LenientJson.decodeFromString<TripPlan>(raw) }.getOrNull()
            revision = maxOf(revision, _plan.value?.revision ?: 0L)
        }
    }

    /** Empty plans retain the revision so a cleared trip cannot accept an old upload. */
    @Synchronized
    fun snapshot(): TripPlan = _plan.value ?: TripPlan(revision = revision)

    @Synchronized
    fun receive(
        remote: TripPlan,
        expectedRevision: Long? = null,
    ): TripPlan? {
        if (expectedRevision != null && expectedRevision != revision) return null
        val next =
            if (expectedRevision == null) {
                TripProgressTracker.mergeIncomingPlan(_plan.value, remote)
            } else {
                remote.copy(updatedAtMs = System.currentTimeMillis())
            }
        save(next)
        return snapshot()
    }

    @Synchronized
    fun save(plan: TripPlan?) {
        val nextRevision = Math.addExact(revision, 1L)
        val cleaned = plan?.copy(
            tripId = plan.tripId.ifBlank { UUID.randomUUID().toString() },
            revision = nextRevision,
        )
        val editor = checkNotNull(prefs) { "Trip plan store is not initialized" }
            .edit()
            .putLong("revision", nextRevision)
        if (cleaned == null) {
            editor.remove(KEY_TRIP_JSON)
        } else {
            editor.putString(KEY_TRIP_JSON, LenientJson.encodeToString(cleaned))
        }
        if (!editor.commit()) throw IOException("Could not save trip plan")
        revision = nextRevision
        _plan.value = cleaned
    }

    @Synchronized
    fun togglePacked(item: String) {
        val current = _plan.value ?: return
        if (item !in current.packing) return
        val packed = if (item in current.packed) current.packed - item else current.packed + item
        save(current.copy(packed = packed, updatedAtMs = System.currentTimeMillis()))
    }

    @Synchronized
    fun onGpsFix(
        latitude: Double,
        longitude: Double,
        speedKmh: Float,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val current = _plan.value ?: return false
        val next = TripProgressTracker.onLocationUpdate(current, latitude, longitude, speedKmh, nowMs) ?: return false
        save(next)
        return true
    }

    @Synchronized
    fun updateStop(
        stopId: Long,
        visited: Boolean? = null,
        skipped: Boolean? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val current = _plan.value ?: return
        var touched = false
        val nextStops =
            current.stops.map { stop ->
                if (stop.id != stopId) {
                    stop
                } else {
                    touched = true
                    val nextVisitedAt =
                        when (visited) {
                            true -> stop.visitedAtMs ?: nowMs
                            false -> null
                            null -> stop.visitedAtMs
                        }
                    val nextSkipped = skipped ?: if (visited == true) false else stop.skipped
                    stop.copy(
                        visitedAtMs = nextVisitedAt,
                        visitedByGps = if (visited != null) false else stop.visitedByGps,
                        skipped = nextSkipped,
                    )
                }
            }
        if (touched) {
            save(current.copy(updatedAtMs = nowMs, stops = nextStops))
        }
    }

    @Synchronized
    fun addStop(
        name: String,
        latitude: Double? = null,
        longitude: Double? = null,
        url: String? = null,
        dayLabel: String? = null,
        note: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val current = _plan.value ?: TripPlan(title = "Road Trip", updatedAtMs = nowMs)
        val stop =
            TripStop(
                id = nowMs + current.stops.size,
                name = trimmed,
                dayLabel = dayLabel?.trim()?.ifEmpty { null },
                note = note?.trim()?.ifEmpty { null },
                latitude = latitude,
                longitude = longitude,
                url = url?.trim()?.ifEmpty { null },
            )
        save(current.copy(updatedAtMs = nowMs, stops = current.stops + stop))
    }

    @Synchronized
    fun removeStop(
        stopId: Long,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val current = _plan.value ?: return
        val nextStops = current.stops.filterNot { it.id == stopId }
        if (nextStops.isEmpty()) {
            save(null)
        } else {
            save(current.copy(updatedAtMs = nowMs, stops = nextStops))
        }
    }

    @Synchronized
    fun resetProgress(nowMs: Long = System.currentTimeMillis()) {
        val current = _plan.value ?: return
        val reset = current.stops.map { it.copy(visitedAtMs = null, visitedByGps = false, skipped = false) }
        save(current.copy(updatedAtMs = nowMs, stops = reset))
    }
}
