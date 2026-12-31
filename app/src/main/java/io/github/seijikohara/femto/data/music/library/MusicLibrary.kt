package io.github.seijikohara.femto.data.music.library

import io.github.seijikohara.femto.data.common.HttpClients
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

private const val PAGE_SIZE = 200

/** How much of one folder the app reads: more rows than anyone scrolls through in a car. */
internal const val MAX_FOLDER_ENTRIES = 2_000

/** The music libraries of the local network: the servers there now, and the folders of each. */
internal class MusicLibrary(
    private val discovery: ServerDiscovery,
    private val browse: suspend (server: MusicServer, folderId: String, start: Int, count: Int) -> Result<LibraryPage>,
) {
    fun servers(): Flow<MusicServer> = discovery.servers()

    /**
     * Read the folder [folderId] page by page and emit all that is read so far after each page, up to
     * [MAX_FOLDER_ENTRIES]. A first page that fails is a failure; a later one ends the list where it is.
     */
    fun entries(
        server: MusicServer,
        folderId: String,
    ): Flow<Result<List<LibraryEntry>>> =
        flow {
            var read = emptyList<LibraryEntry>()
            var start = 0
            while (true) {
                val page =
                    browse(server, folderId, start, PAGE_SIZE).getOrElse { error ->
                        if (start == 0) emit(Result.failure(error))
                        return@flow
                    }
                read = (read + page.entries).distinctBy { it.id }
                emit(Result.success(read))
                start += page.returned
                if (page.returned <= 0 || start >= minOf(page.total ?: Int.MAX_VALUE, MAX_FOLDER_ENTRIES)) return@flow
            }
        }

    companion object {
        fun onLocalNetwork(): MusicLibrary =
            ContentDirectoryApi(HttpClients.lan).let { api -> MusicLibrary(SsdpServerDiscovery(api), api::browse) }
    }
}
