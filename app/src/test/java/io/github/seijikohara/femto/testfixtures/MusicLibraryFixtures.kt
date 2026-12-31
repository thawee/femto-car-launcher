package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.music.library.LastQueue
import io.github.seijikohara.femto.data.music.library.LastQueueStore
import io.github.seijikohara.femto.data.music.library.LibraryEntry
import io.github.seijikohara.femto.data.music.library.LibraryPage
import io.github.seijikohara.femto.data.music.library.MusicLibrary
import io.github.seijikohara.femto.data.music.library.MusicServer
import io.github.seijikohara.femto.data.music.library.ServerDiscovery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException

internal fun fakeMusicServer(
    id: String = "uuid:phone",
    name: String = "MusicMate (Phone)",
): MusicServer = MusicServer(id, name, "http://192.168.43.1:49152/control".toHttpUrl())

internal fun fakeLibraryTrack(
    id: String,
    mimeType: String = "audio/flac",
): LibraryEntry.Track =
    LibraryEntry.Track(
        id = id,
        title = "Song $id",
        artist = FAKE_TRACK_ARTIST,
        album = null,
        url = "http://192.168.43.1:9000/music/$id/file.flac",
        artUrl = null,
        mimeType = mimeType,
    )

/** A [MusicLibrary] over fixed [servers] and [folders]. A folder outside the map fails; [asked] keeps each page asked. */
internal class FakeMusicLibrary(
    var servers: List<MusicServer> = listOf(fakeMusicServer()),
    var folders: Map<String, List<LibraryEntry>> = emptyMap(),
) {
    /** The most a server gives in one answer, whatever is asked for. */
    var pageLimit = Int.MAX_VALUE

    val asked = mutableListOf<Pair<String, Int>>()

    val library =
        MusicLibrary(
            discovery = ServerDiscovery { servers.asFlow() },
            browse = { _, folderId, start, count ->
                asked += folderId to start
                folders[folderId]
                    ?.let { page(it, start, count) }
                    ?: Result.failure(IOException("no such folder"))
            },
        )

    private fun page(
        folder: List<LibraryEntry>,
        start: Int,
        count: Int,
    ) = folder.drop(start).take(minOf(count, pageLimit)).let { Result.success(LibraryPage(it, it.size, folder.size)) }
}

internal class FakeLastQueueStore(
    initial: LastQueue? = null,
) : LastQueueStore {
    override val last = MutableStateFlow(initial)

    override suspend fun save(queue: LastQueue) {
        last.value = queue
    }
}
