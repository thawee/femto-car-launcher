package io.github.seijikohara.femto.data.weather

import android.util.Log
import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.common.awaitUse
import io.github.seijikohara.femto.data.common.download.requestTo
import io.github.seijikohara.femto.data.common.runCatchingExceptionsUnlessCancelled
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import java.util.Locale

private const val TAG = "AirQualityApi"
private const val AIR_QUALITY_PATH = "/v1/air-quality"
private const val PM25_GOOD_MAX = 15.0
private const val PM25_MODERATE_MAX = 35.0
private const val PM25_POOR_MAX = 55.0

/** Broad PM2.5 air quality bands (µg/m³) for glanceable camp and road-trip decisions. */
internal enum class AirQualityBand {
    GOOD,
    MODERATE,
    POOR,
    VERY_POOR,
    ;

    val isWarning: Boolean
        get() = this == POOR || this == VERY_POOR
}

internal fun airQualityBand(pm25UgM3: Double): AirQualityBand =
    when {
        pm25UgM3 <= PM25_GOOD_MAX -> AirQualityBand.GOOD
        pm25UgM3 <= PM25_MODERATE_MAX -> AirQualityBand.MODERATE
        pm25UgM3 <= PM25_POOR_MAX -> AirQualityBand.POOR
        else -> AirQualityBand.VERY_POOR
    }

/**
 * Keyless Open-Meteo Air Quality client returning current PM2.5 (µg/m³). Coordinates are
 * rounded to four decimals to match [MetNorwayApi] caching and privacy behaviour. Any
 * network or decoding failure returns null so weather cards degrade quietly.
 */
internal class AirQualityApi(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val userAgent: String,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun pm25(
        latitude: Double,
        longitude: Double,
    ): Double? =
        withContext(ioDispatcher) {
            if (baseUrl.isBlank()) return@withContext null
            val lat = String.format(Locale.ROOT, "%.4f", latitude)
            val lon = String.format(Locale.ROOT, "%.4f", longitude)
            val url = "${baseUrl.trimEnd('/')}$AIR_QUALITY_PATH?latitude=$lat&longitude=$lon&current=pm2_5"
            runCatchingExceptionsUnlessCancelled {
                client.newCall(requestTo(url, userAgent).build()).awaitUse { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "air quality HTTP ${response.code}")
                        return@awaitUse null
                    }
                    val body = response.body.string()
                    LenientJson
                        .decodeFromString<AirQualityResponse>(body)
                        .current
                        ?.pm25
                        ?.takeIf { it.isFinite() && it >= 0.0 }
                }
            }.getOrElse { error ->
                Log.w(TAG, "air quality failed: ${error.javaClass.simpleName}")
                null
            }
        }
}

@Serializable
private data class AirQualityResponse(
    val current: CurrentAirQuality? = null,
)

@Serializable
private data class CurrentAirQuality(
    @SerialName("pm2_5")
    val pm25: Double? = null,
)
