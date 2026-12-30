package io.github.seijikohara.femto.data.copilot

import io.github.seijikohara.femto.data.common.LenientJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Fetches and caches road speed limits (`maxspeed`) from OpenStreetMap Overpass in ~5 km
 * grid cells (cached on disk for 45 days so repeat drives work offline with minimal network use).
 */
internal data class CachedRoadSpeed(
    val maxSpeedKmh: Int,
    val points: List<Pair<Double, Double>>,
)

@Serializable
private data class CachedCellPayload(
    val fetchedAtMs: Long,
    val roads: List<CachedRoadDto>,
)

@Serializable
private data class CachedRoadDto(
    val maxSpeedKmh: Int,
    val lats: List<Double>,
    val lons: List<Double>,
)

@Serializable
private data class OverpassResponse(
    val elements: List<OverpassElement> = emptyList(),
)

@Serializable
private data class OverpassElement(
    val tags: Map<String, String> = emptyMap(),
    val geometry: List<OverpassNode> = emptyList(),
)

@Serializable
private data class OverpassNode(
    val lat: Double,
    val lon: Double,
)

internal class SpeedLimitApi(
    private val cacheDir: File,
    private val userAgent: String,
    private val client: OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build(),
) {
    private val memoryCache = HashMap<String, List<CachedRoadSpeed>>()

    suspend fun speedLimitAt(
        latitude: Double,
        longitude: Double,
        nowMs: Long = System.currentTimeMillis(),
    ): Int? =
        withContext(Dispatchers.IO) {
            val cellLat = floor(latitude / CELL_DEG)
            val cellLon = floor(longitude / CELL_DEG)
            val key = "${cellLat.toInt()}_${cellLon.toInt()}"
            val roads = memoryCache[key] ?: loadOrFetchCell(key, cellLat * CELL_DEG, cellLon * CELL_DEG, nowMs)
            nearestSpeedLimit(latitude, longitude, roads)
        }

    private fun loadOrFetchCell(
        key: String,
        south: Double,
        west: Double,
        nowMs: Long,
    ): List<CachedRoadSpeed> {
        val dir = File(cacheDir, "speed_limits").apply { mkdirs() }
        val file = File(dir, "$key.json")
        if (file.isFile) {
            try {
                val cached = LenientJson.decodeFromString<CachedCellPayload>(file.readText())
                if (nowMs - cached.fetchedAtMs < CACHE_TTL_MS) {
                    val list =
                        cached.roads.map { r ->
                            CachedRoadSpeed(r.maxSpeedKmh, r.lats.zip(r.lons))
                        }
                    memoryCache[key] = list
                    return list
                }
            } catch (_: Exception) {
            }
        }
        val north = south + CELL_DEG
        val east = west + CELL_DEG
        val query = "[out:json][timeout:12];way[highway][maxspeed]($south,$west,$north,$east);out tags geom;"
        val fetched =
            try {
                val req =
                    Request
                        .Builder()
                        .url(OVERPASS_URL)
                        .header("User-Agent", userAgent)
                        .post("data=$query".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                        .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return emptyList()
                    val body = resp.body.string()
                    parseOverpassRoads(body)
                }
            } catch (_: Exception) {
                return emptyList()
            }
        memoryCache[key] = fetched
        try {
            val dto =
                CachedCellPayload(
                    fetchedAtMs = nowMs,
                    roads =
                        fetched.map { r ->
                            CachedRoadDto(r.maxSpeedKmh, r.points.map { it.first }, r.points.map { it.second })
                        },
                )
            file.writeText(LenientJson.encodeToString(dto))
        } catch (_: Exception) {
        }
        return fetched
    }

    internal companion object {
        private const val CELL_DEG = 0.045
        private const val CACHE_TTL_MS = 45L * 24 * 60 * 60 * 1000
        private const val OVERPASS_URL = "https://overpass-api.de/api/interpreter"
        private const val MATCH_RADIUS_M = 45.0

        fun parseMaxSpeedKmh(raw: String?): Int? {
            val text = raw?.trim()?.lowercase() ?: return null
            val num = Regex("""^(\d{2,3})""")
                .find(text)
                ?.groupValues
                ?.get(1)
                ?.toIntOrNull() ?: return null
            val kmh = if ("mph" in text) (num * 1.60934).toInt() else num
            return kmh.takeIf { it in 15..160 }
        }

        fun parseOverpassRoads(json: String): List<CachedRoadSpeed> {
            val parsed =
                runCatching { LenientJson.decodeFromString<OverpassResponse>(json) }.getOrNull() ?: return emptyList()
            return parsed.elements.mapNotNull { el ->
                val speed = parseMaxSpeedKmh(el.tags["maxspeed"]) ?: return@mapNotNull null
                if (el.geometry.isEmpty()) return@mapNotNull null
                CachedRoadSpeed(speed, el.geometry.map { it.lat to it.lon })
            }
        }

        fun nearestSpeedLimit(
            lat: Double,
            lon: Double,
            roads: List<CachedRoadSpeed>,
        ): Int? {
            var bestDist = MATCH_RADIUS_M
            var bestSpeed: Int? = null
            for (road in roads) {
                for ((pLat, pLon) in road.points) {
                    val d = haversineMeters(lat, lon, pLat, pLon)
                    if (d < bestDist) {
                        bestDist = d
                        bestSpeed = road.maxSpeedKmh
                    }
                }
            }
            return bestSpeed
        }

        private fun haversineMeters(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double,
        ): Double {
            val r = 6_371_000.0
            val dLat = (lat2 - lat1) * PI / 180.0
            val dLon = (lon2 - lon1) * PI / 180.0
            val a =
                sin(dLat / 2) * sin(dLat / 2) +
                    cos(lat1 * PI / 180.0) * cos(lat2 * PI / 180.0) * sin(dLon / 2) * sin(dLon / 2)
            return 2 * r * atan2(sqrt(a), sqrt(1 - a))
        }
    }
}
