package io.github.seijikohara.femto.ui.musiclibrary

import io.github.seijikohara.femto.data.music.library.LibraryEntry
import io.github.seijikohara.femto.data.music.library.MusicServer

/** What the music library panel shows. */
internal data class MusicLibraryUiState(
    /** The open folder's name, or null at the list of servers. */
    val title: String? = null,
    /** The open folder, by which the panel keeps how far each list was scrolled. */
    val folderId: String? = null,
    /** Whether a step back stays in the panel. */
    val canGoBack: Boolean = false,
    val content: MusicLibraryContent = MusicLibraryContent.Loading(searching = true),
)

internal sealed interface MusicLibraryContent {
    /** Waiting: for a server to answer the search when [searching], else for a folder. */
    data class Loading(
        val searching: Boolean,
    ) : MusicLibraryContent

    data object NoServer : MusicLibraryContent

    /** The server is known, but did not give the folder. */
    data object Failed : MusicLibraryContent

    /** More than one server answered. */
    data class Servers(
        val servers: List<MusicServer>,
    ) : MusicLibraryContent

    data class Entries(
        val entries: List<LibraryEntry>,
    ) : MusicLibraryContent
}

internal sealed interface MusicLibraryAction {
    /** The panel opened: search again unless a library is already open. */
    data object Opened : MusicLibraryAction

    data object Retry : MusicLibraryAction

    data object Back : MusicLibraryAction

    data class OpenServer(
        val server: MusicServer,
    ) : MusicLibraryAction

    data class OpenFolder(
        val folder: LibraryEntry.Folder,
    ) : MusicLibraryAction

    /** Play the open folder from [track] on. */
    data class Play(
        val track: LibraryEntry.Track,
    ) : MusicLibraryAction

    data class PlayAll(
        val shuffle: Boolean,
    ) : MusicLibraryAction
}
