package io.github.seijikohara.femto.ui.musiclibrary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seijikohara.femto.data.music.library.LIBRARY_ROOT_ID
import io.github.seijikohara.femto.data.music.library.LibraryEntry
import io.github.seijikohara.femto.data.music.library.LibraryPlayRequest
import io.github.seijikohara.femto.data.music.library.LibraryPlayer
import io.github.seijikohara.femto.data.music.library.MusicLibrary
import io.github.seijikohara.femto.data.music.library.MusicServer
import io.github.seijikohara.femto.data.music.library.playableTracks
import io.github.seijikohara.femto.ui.common.application
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Walks the music library of a server on the local network. It outlives the panel, so the panel reopens on the folder
 * it was closed on: the next album is one tap away.
 */
internal class MusicLibraryViewModel(
    private val library: MusicLibrary,
    private val play: suspend (LibraryPlayRequest) -> Boolean,
    private val random: Random = Random,
) : ViewModel() {
    private data class Place(
        val server: MusicServer,
        val folder: LibraryEntry.Folder,
        // What was read of the folder, so that a step back shows the list at once, where it was left.
        val entries: List<LibraryEntry>? = null,
    )

    private val state = MutableStateFlow(MusicLibraryUiState())
    val uiState: StateFlow<MusicLibraryUiState> = state.asStateFlow()

    // The folders from the server's top to the one open, and the servers the last search found.
    private var path = emptyList<Place>()
    private var servers = emptyList<MusicServer>()
    private var loading: Job? = null

    fun onAction(action: MusicLibraryAction) {
        when (action) {
            MusicLibraryAction.Opened -> reopen()
            MusicLibraryAction.Retry -> search()
            MusicLibraryAction.Back -> goBack()
            is MusicLibraryAction.OpenServer -> open(listOf(action.server.top()))
            is MusicLibraryAction.OpenFolder -> path.lastOrNull()?.let { open(path + Place(it.server, action.folder)) }
            is MusicLibraryAction.Play -> play(shuffle = false) { tracks -> tracks.indexOf(action.track) }
            is MusicLibraryAction.PlayAll -> play(action.shuffle) { if (action.shuffle) random.nextInt(it.size) else 0 }
        }
    }

    private fun reopen() {
        val server = path.lastOrNull()?.server
        when {
            loading?.isActive == true -> Unit
            server == null || state.value.content !is MusicLibraryContent.Entries -> search()
            else -> loading = viewModelScope.launch { if (library.hasMoved(server)) search() }
        }
    }

    // The addresses in the lists are of no use once the phone has another one. A server that does not answer now is no
    // reason to take the list away.
    private suspend fun MusicLibrary.hasMoved(server: MusicServer): Boolean =
        servers().firstOrNull { it.id == server.id }?.let { it != server } == true

    // Always from the search: a server that stopped answering may be back at another address.
    private fun search() {
        path = emptyList()
        servers = emptyList()
        state.value = MusicLibraryUiState()
        loading?.cancel()
        loading =
            viewModelScope.launch {
                library.servers().collect { servers = servers + it }
                when (servers.size) {
                    0 -> state.update { it.copy(content = MusicLibraryContent.NoServer) }
                    1 -> open(listOf(servers.single().top()))
                    else -> showServers()
                }
            }
    }

    private fun showServers() {
        path = emptyList()
        state.value = MusicLibraryUiState(content = MusicLibraryContent.Servers(servers))
    }

    private fun goBack() {
        when {
            path.size > 1 -> open(path.dropLast(1))
            servers.size > 1 -> showServers()
        }
    }

    private fun open(newPath: List<Place>) {
        val place = newPath.last()
        path = newPath
        state.value =
            MusicLibraryUiState(
                title = place.folder.title,
                folderId = place.folder.id,
                canGoBack = newPath.size > 1 || servers.size > 1,
                content =
                    place.entries?.let(MusicLibraryContent::Entries)
                        ?: MusicLibraryContent.Loading(searching = false),
            )
        // Whole lists only: a step back to a folder that was left while it was read reads it again.
        var read: List<LibraryEntry>? = null
        val previous = loading
        loading =
            viewModelScope.launch {
                if (place.entries != null) return@launch
                library.entries(place.server, place.folder.id).collect { result ->
                    val content =
                        result.fold(
                            onSuccess = { MusicLibraryContent.Entries(it) },
                            onFailure = { MusicLibraryContent.Failed },
                        )
                    read = result.getOrNull()
                    state.update { it.copy(content = content) }
                }
                path = newPath.dropLast(1) + place.copy(entries = read)
            }
        // Last, because the search that found the only server opens it from its own job.
        previous?.cancel()
    }

    private fun play(
        shuffle: Boolean,
        startIndex: (List<LibraryEntry.Track>) -> Int,
    ) {
        val place = path.lastOrNull() ?: return
        val tracks = (state.value.content as? MusicLibraryContent.Entries)?.entries?.playableTracks().orEmpty()
        if (tracks.isEmpty()) return
        val request =
            LibraryPlayRequest(
                server = place.server,
                folderId = place.folder.id,
                tracks = tracks,
                startIndex = startIndex(tracks),
                shuffle = shuffle,
            )
        viewModelScope.launch {
            if (!play(request)) state.update { it.copy(content = MusicLibraryContent.Failed) }
        }
    }

    private fun MusicServer.top() = Place(this, LibraryEntry.Folder(LIBRARY_ROOT_ID, name))
}

internal val MusicLibraryViewModelFactory: ViewModelProvider.Factory =
    viewModelFactory {
        initializer {
            MusicLibraryViewModel(
                library = MusicLibrary.onLocalNetwork(),
                play = LibraryPlayer.shared.get(application())::play,
            )
        }
    }
