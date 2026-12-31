package io.github.seijikohara.femto.data.music.library

import okhttp3.HttpUrl

/** The id every media server gives the top of its library. */
internal const val LIBRARY_ROOT_ID = "0"

/**
 * A media server on the local network. [id] is its unique device name, which stays the same when its address changes,
 * and [controlUrl] is where its content directory takes requests.
 */
internal data class MusicServer(
    val id: String,
    val name: String,
    val controlUrl: HttpUrl,
)

/** One row of a server's library: a [Folder] to open, or a [Track] to play. */
internal sealed interface LibraryEntry {
    val id: String
    val title: String

    data class Folder(
        override val id: String,
        override val title: String,
    ) : LibraryEntry

    data class Track(
        override val id: String,
        override val title: String,
        val artist: String?,
        val album: String?,
        val url: String,
        val artUrl: String?,
        val mimeType: String?,
        val fallbackArtUrl: String? = null,
    ) : LibraryEntry {
        /** False for the formats the platform player has no reader for, whatever the device. */
        val playable: Boolean get() = mimeType?.lowercase() !in UnplayableMimeTypes
    }
}

/**
 * One answer of a server: the folder's [entries] from the asked position on that the app can use, how many the server
 * [returned], used or not, and how many the folder has in [total], or null when the server does not say.
 */
internal data class LibraryPage(
    val entries: List<LibraryEntry>,
    val returned: Int,
    val total: Int?,
)

/** The tracks to play from one folder of one server, starting with the one at [startIndex], [startPositionMs] in. */
internal data class LibraryPlayRequest(
    val server: MusicServer,
    val folderId: String,
    val tracks: List<LibraryEntry.Track>,
    val startIndex: Int = 0,
    val startPositionMs: Long = 0L,
    val shuffle: Boolean = false,
)

private val UnplayableMimeTypes =
    setOf("audio/x-dsd", "audio/x-dsf", "audio/x-dff", "audio/dsd", "audio/x-aiff", "audio/aiff")
