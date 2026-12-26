package io.github.seijikohara.femto.data.camp

import android.util.Log
import io.github.seijikohara.femto.data.common.awaitUse
import io.github.seijikohara.femto.data.common.download.copyChunks
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection.HTTP_FORBIDDEN
import java.net.HttpURLConnection.HTTP_NOT_FOUND
import java.net.HttpURLConnection.HTTP_UNAUTHORIZED
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "CampMapApi"

// A map of 1,300 places is 4 MB of KML, most of it descriptions. A longer one is cut, and so read as a failure.
private const val MAX_KML_BYTES = 16L * 1024 * 1024

internal sealed interface CampMapResult {
    data class Read(
        val map: CampMap,
    ) : CampMapResult

    /** The map is private or gone. */
    data object NotPublic : CampMapResult

    data object Failed : CampMapResult
}

/**
 * Reads a public Google My Maps map as KML, the address its own "Export to KML" network link holds. Like the font
 * catalog, the request carries no name of the app or its version.
 */
internal class CampMapApi(
    private val client: OkHttpClient,
    private val baseUrl: String = "https://www.google.com",
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun read(id: String): CampMapResult =
        withContext(ioDispatcher) {
            runCatching {
                val request =
                    Request
                        .Builder()
                        .url("${baseUrl.trimEnd('/')}/maps/d/kml?mid=$id&forcekml=1")
                        .build()
                client.newCall(request).awaitUse { response ->
                    when (response.code) {
                        HTTP_UNAUTHORIZED, HTTP_FORBIDDEN, HTTP_NOT_FOUND -> {
                            CampMapResult.NotPublic
                        }

                        in 200..299 -> {
                            val kml = ByteArrayOutputStream()
                            response.body.byteStream().copyChunks(kml, limit = MAX_KML_BYTES)
                            CampMapResult.Read(readCampMap(kml.toByteArray().inputStream(), nowMs()))
                        }

                        else -> {
                            Log.w(TAG, "map HTTP ${response.code}")
                            CampMapResult.Failed
                        }
                    }
                }
            }.onFailure {
                if (it is CancellationException) throw it
                // The failure class only: the message can name the map.
                Log.w(TAG, "map not read: ${it.javaClass.simpleName}")
            }.getOrDefault(CampMapResult.Failed)
        }
}
