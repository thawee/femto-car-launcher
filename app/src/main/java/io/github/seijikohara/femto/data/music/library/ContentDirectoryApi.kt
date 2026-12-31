package io.github.seijikohara.femto.data.music.library

import io.github.seijikohara.femto.data.common.awaitUse
import io.github.seijikohara.femto.data.common.runCatchingExceptionsUnlessCancelled
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.IOException

// MusicMate uses the first User-Agent token as the renderer name.
internal const val LIBRARY_USER_AGENT = "Campervan/1.0 (Goodmiles Cabin)"

private const val SERVICE = "urn:schemas-upnp-org:service:ContentDirectory:1"
private val XmlType = "text/xml; charset=\"utf-8\"".toMediaType()

// A page of a hundred tracks is under 200 KB. A device that sends more than this is not a music server worth reading.
private const val MAX_ANSWER_BYTES = 8L * 1024 * 1024

/** Reads one media server's description and lists. A server that cannot be reached or read is a failure. */
internal class ContentDirectoryApi(
    private val client: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Fetch the device description at [location]; null inside a success when the device has no library. */
    suspend fun describe(location: HttpUrl): Result<MusicServer?> =
        request(Request.Builder().url(location).build()) { parseServerOrNull(it, location) }

    /** List the folder [folderId], [count] entries from [start] on. */
    suspend fun browse(
        server: MusicServer,
        folderId: String,
        start: Int,
        count: Int,
    ): Result<LibraryPage> =
        request(
            Request
                .Builder()
                .url(server.controlUrl)
                .header("SOAPACTION", "\"$SERVICE#Browse\"")
                .post(browseBody(folderId, start, count).toRequestBody(XmlType))
                .build(),
        ) { parseBrowseAnswer(it, server.controlUrl) }

    private suspend fun <T> request(
        request: Request,
        parse: (String) -> T,
    ): Result<T> =
        withContext(ioDispatcher) {
            runCatchingExceptionsUnlessCancelled {
                val identified = request.newBuilder().header("User-Agent", LIBRARY_USER_AGENT).build()
                client.newCall(identified).awaitUse { response -> parse(response.boundedText()) }
            }
        }

    private fun Response.boundedText(): String {
        if (!isSuccessful) throw IOException("HTTP $code")
        val source = body.source()
        if (source.request(MAX_ANSWER_BYTES + 1)) throw IOException("answer too large")
        return source.readUtf8()
    }
}

private fun browseBody(
    folderId: String,
    start: Int,
    count: Int,
): String =
    """<?xml version="1.0" encoding="utf-8"?>""" +
        """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" """ +
        """s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>""" +
        """<u:Browse xmlns:u="$SERVICE"><ObjectID>${folderId.xmlEscaped()}</ObjectID>""" +
        "<BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter>" +
        "<StartingIndex>$start</StartingIndex><RequestedCount>$count</RequestedCount>" +
        "<SortCriteria></SortCriteria></u:Browse></s:Body></s:Envelope>"
