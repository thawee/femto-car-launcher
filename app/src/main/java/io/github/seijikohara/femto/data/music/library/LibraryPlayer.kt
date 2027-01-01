@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.data.music.library

import android.content.ComponentName
import android.content.Context
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.seijikohara.femto.data.common.HttpClients
import io.github.seijikohara.femto.data.common.ProcessSingleton
import io.github.seijikohara.femto.data.common.awaitUse
import io.github.seijikohara.femto.data.common.runCatchingUnlessCancelled
import io.github.seijikohara.femto.data.music.LastPlayedTrack
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.music.MusicCommand
import io.github.seijikohara.femto.data.music.NowPlaying
import io.github.seijikohara.femto.data.music.QUEUE_UPCOMING_LIMIT
import io.github.seijikohara.femto.data.music.QueueEntry
import io.github.seijikohara.femto.data.music.nextRepeatMode
import io.github.seijikohara.femto.data.music.repeatModeOf
import io.github.seijikohara.femto.data.music.toPlayerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.random.Random

private const val TAG = "LibraryPlayer"

/** The longest queue handed to the player, and how much of it lies before the track that was picked. */
internal const val MAX_QUEUE = 500
private const val QUEUE_BEFORE_PICKED = 50

// Head units lose power with the ignition, without a warning: the place in the track is saved as it plays.
private const val SAVE_EVERY_MS = 15_000L

// The full-screen player's cover is about this wide; the files can be several times that.
private const val COVER_PX = 720
private const val MAX_COVER_BYTES = 12L * 1024 * 1024

/**
 * The launcher's own music player, over the tracks of a [MusicLibrary]. It lives as long as the process and speaks to
 * [LibraryPlaybackService] through [connect], which it calls first when something is to play: a launcher whose owner
 * has no music server never starts the service. Every call runs on the main thread, where media3 wants its players.
 */
internal class LibraryPlayer(
    private val library: MusicLibrary,
    private val store: LastQueueStore,
    private val packageName: String,
    private val scope: CoroutineScope,
    private val connect: suspend (onLost: () -> Unit) -> Player,
    private val loadCover: suspend (url: String) -> ImageBitmap?,
    private val nowElapsedMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private val player = MutableStateFlow<Player?>(null)
    private val connecting = Mutex()

    // What plays, with its tracks in the folder's order. The shuffle is the order this class gives the player's items,
    // not the player's own shuffle mode: that one starts at a random place in its order and ends where the order ends.
    private var playing: LibraryPlayRequest? = null
    private var saving: Job? = null

    // Counts what was asked for: a resume that took long to find its music must not replace a newer choice.
    private var latestStart = 0

    /** The music card's state for this player: its track, the one it stopped at, or nothing. */
    val cardState: Flow<MusicCardState> =
        combine(
            player.flatMapLatest { it?.nowPlaying() ?: flowOf(null) },
            store.last,
        ) { nowPlaying, last ->
            nowPlaying?.let(MusicCardState::Playing) ?: last?.offer() ?: MusicCardState.NoActiveSession
        }.distinctUntilChanged().flowOn(Dispatchers.Main.immediate)

    /** Play [request] in place of what is playing. Returns false when the player cannot start. */
    suspend fun play(request: LibraryPlayRequest): Boolean =
        withContext(Dispatchers.Main.immediate) {
            val start = ++latestStart
            val queue = queueOf(request).takeIf { it.tracks.isNotEmpty() } ?: return@withContext false
            val player = connectedPlayerOrNull() ?: return@withContext false
            if (start != latestStart) return@withContext false
            playing = queue
            val picked = queue.tracks[queue.startIndex]
            val order = queue.tracks.inPlayingOrder(picked, queue.shuffle)
            player.setMediaItems(order.map { it.toMediaItem() }, order.indexOf(picked), request.startPositionMs)
            player.prepare()
            player.play()
            saveWhilePlaying(player)
            true
        }

    /** Go on where the player stopped before the device was switched off; false when that music is not there now. */
    suspend fun resume(): Boolean =
        withContext(Dispatchers.Main.immediate) {
            val start = ++latestStart
            val request = lastRequestOrNull()
            when {
                // Something else was started meanwhile, and it stays.
                start != latestStart -> true

                request == null -> false

                else -> play(request)
            }
        }

    private suspend fun lastRequestOrNull(): LibraryPlayRequest? {
        val last = store.last.first() ?: return null
        val server = library.servers().firstOrNull { it.id == last.serverId } ?: return null
        val tracks = library.allTracks(server, last.folderId)
        return tracks.indexOfFirst { it.id == last.trackId }.takeIf { it >= 0 }?.let { index ->
            LibraryPlayRequest(server, last.folderId, tracks, index, last.positionMs, last.shuffle)
        }
    }

    /** Switching away also cancels a resume still searching for the phone. */
    fun pauseForExternalPlayer() {
        latestStart++
        player.value?.pause()
    }

    /** Resume the current queue without toggling off a track just started by a DLNA controller. */
    fun resumeCurrent() {
        val current = player.value ?: return
        if (!current.wantsToPlay()) current.playOrPause()
    }

    fun send(command: MusicCommand) {
        val player = player.value ?: return
        when (command) {
            MusicCommand.PlayPause -> {
                player.playOrPause()
            }

            MusicCommand.SkipNext -> {
                player.seekToNext()
            }

            MusicCommand.SkipPrevious -> {
                player.seekToPrevious()
            }

            is MusicCommand.SeekTo -> {
                player.seekTo(command.positionMs)
            }

            MusicCommand.ToggleShuffle -> {
                player.toggleShuffle()
            }

            MusicCommand.CycleRepeat -> {
                player.repeatMode =
                    nextRepeatMode(repeatModeOf(player.repeatMode)).toPlayerMode()
            }

            is MusicCommand.SkipToQueueItem -> {
                player.seekToDefaultPosition(command.queueItemId.toInt())
            }
        }
    }

    // A failure leaves the player idle and the end of the queue leaves it ended: Play works from both.
    private fun Player.playOrPause() {
        when {
            wantsToPlay() -> pause()
            playbackState == Player.STATE_IDLE && playerError != null -> retry()
            else -> startAgain()
        }
    }

    private fun Player.startAgain() {
        if (playbackState == Player.STATE_ENDED) seekToDefaultPosition(0)
        if (playbackState == Player.STATE_IDLE) prepare()
        play()
    }

    // The phone may be back at another address, so the music is looked for again before the old address is tried.
    private fun Player.retry() {
        scope.launch { if (!resume()) startAgain() }
    }

    // Reorder the queue around the track that plays, which goes on undisturbed.
    private fun Player.toggleShuffle() {
        val request = playing ?: return
        val current = request.tracks.find { it.id == currentMediaItem?.mediaId } ?: return
        val shuffle = !request.shuffle
        playing = request.copy(shuffle = shuffle)
        val order = request.tracks.inPlayingOrder(current, shuffle)
        val index = order.indexOf(current)
        removeMediaItems(currentMediaItemIndex + 1, mediaItemCount)
        removeMediaItems(0, currentMediaItemIndex)
        addMediaItems(0, order.take(index).map { it.toMediaItem() })
        addMediaItems(index + 1, order.drop(index + 1).map { it.toMediaItem() })
    }

    // One at a time: two starts at once would each build a connection, and one of them would never be released.
    // Remote queues are transient. Keep the last browsed folder available for offline resume.
    internal val activePlayer: Player? get() = player.value

    internal suspend fun playRemote(
        tracks: List<LibraryEntry.Track>,
        positionMs: Long,
    ): Boolean {
        val start = ++latestStart
        val target = connectedPlayerOrNull() ?: return false
        if (start != latestStart) return false
        saving?.cancel()
        playing = null
        target.setMediaItems(tracks.map { it.toMediaItem() }, 0, positionMs)
        target.prepare()
        target.play()
        return true
    }

    private suspend fun connectedPlayerOrNull(): Player? =
        connecting.withLock {
            player.value ?: runCatchingUnlessCancelled(
                onFailure = { Log.e(TAG, "playback service not reached: ${it.javaClass.simpleName}") },
            ) { connect(::forgetPlayer) }.getOrNull()?.also { player.value = it }
        }

    private fun forgetPlayer() {
        saving?.cancel()
        player.value = null
    }

    private fun saveWhilePlaying(player: Player) {
        saving?.cancel()
        saving =
            scope.launch {
                player
                    .changes()
                    .conflate()
                    .transformLatest {
                        emit(Unit)
                        while (player.isPlaying) {
                            delay(SAVE_EVERY_MS)
                            emit(Unit)
                        }
                    }.collect { player.lastQueueOrNull()?.let { store.save(it) } }
            }
    }

    private fun Player.lastQueueOrNull(): LastQueue? {
        val request = playing ?: return null
        // A queue that ended starts over, as Play does.
        val ended = playbackState == Player.STATE_ENDED && mediaItemCount > 0
        val item = (if (ended) getMediaItemAt(0) else currentMediaItem) ?: return null
        return LastQueue(
            serverId = request.server.id,
            serverName = request.server.name,
            folderId = request.folderId,
            trackId = item.mediaId,
            title = item.mediaMetadata.title.toString(),
            artist = item.mediaMetadata.artist?.toString(),
            positionMs = if (ended) 0L else max(0L, currentPosition),
            shuffle = request.shuffle,
        )
    }

    private fun Player.nowPlaying(): Flow<NowPlaying?> =
        changes()
            .map {
                val item = currentMediaItem
                val url = item?.mediaMetadata?.artworkUri?.toString()
                val track = playing?.tracks?.firstOrNull { it.id == item?.mediaId && it.artUrl == url }
                TrackCover(url, track?.fallbackArtUrl, mediaMetadata.artworkData)
            }.distinctUntilChanged()
            .flatMapLatest { art ->
                combine(
                    changes(),
                    flowOf(art).map { it.load(loadCover) }.onStart { emit(null) },
                ) { _, cover -> snapshotOrNull(cover) }
            }

    private fun Player.snapshotOrNull(cover: ImageBitmap?): NowPlaying? =
        currentMediaItem?.mediaMetadata?.let { metadata ->
            NowPlaying(
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString(),
                album = metadata.albumTitle?.toString(),
                albumArt = cover,
                isPlaying = wantsToPlay(),
                positionMs = max(0L, currentPosition),
                durationMs = duration.takeIf { it != C.TIME_UNSET } ?: 0L,
                packageName = packageName,
                // Still while the network is waited for, though the button already says Pause.
                playbackSpeed = if (isPlaying) 1f else 0f,
                positionUpdateTimeMs = nowElapsedMs(),
                appLabel = playing?.server?.name,
                canSeek = isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM),
                canShuffle = true,
                canRepeat = true,
                canSkipToQueueItem = true,
                shuffleOn = playing?.shuffle == true,
                repeatMode = repeatModeOf(repeatMode),
                queue = upcoming(),
            )
        }

    private fun LastQueue.offer(): MusicCardState.LastPlayed =
        MusicCardState.LastPlayed(track = LastPlayedTrack(packageName, title, artist), appName = serverName)

    companion object {
        val shared =
            ProcessSingleton { app ->
                LibraryPlayer(
                    library = MusicLibrary.onLocalNetwork(),
                    store = LastQueuePreferences(app),
                    packageName = app.packageName,
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
                    connect = { onLost -> connectToService(app, onLost) },
                    loadCover = AlbumArtCache(::loadCover)::load,
                )
            }
    }
}

/** Every playable track of the folder, for a queue made without the list on screen. */
internal suspend fun MusicLibrary.allTracks(
    server: MusicServer,
    folderId: String,
): List<LibraryEntry.Track> {
    var tracks = emptyList<LibraryEntry.Track>()
    entries(server, folderId).collect { read -> read.onSuccess { tracks = it.playableTracks() } }
    return tracks
}

internal fun List<LibraryEntry>.playableTracks(): List<LibraryEntry.Track> =
    filterIsInstance<LibraryEntry.Track>().filter { it.playable }

/** Cut [request] down to a queue the player handles: the tracks around the picked one, or a random draw to shuffle. */
internal fun queueOf(
    request: LibraryPlayRequest,
    random: Random = Random,
): LibraryPlayRequest {
    val picked = request.tracks.getOrNull(request.startIndex) ?: return request.copy(tracks = emptyList())
    if (request.tracks.size <= MAX_QUEUE) return request
    val tracks =
        if (request.shuffle) {
            listOf(picked) + (request.tracks - picked).shuffled(random).take(MAX_QUEUE - 1)
        } else {
            request.tracks.drop(max(0, request.startIndex - QUEUE_BEFORE_PICKED)).take(MAX_QUEUE)
        }
    return request.copy(tracks = tracks, startIndex = tracks.indexOf(picked))
}

/** These tracks as they are, or [first] and then all others in a random order. */
internal fun List<LibraryEntry.Track>.inPlayingOrder(
    first: LibraryEntry.Track,
    shuffle: Boolean,
    random: Random = Random,
): List<LibraryEntry.Track> = if (shuffle) listOf(first) + (this - first).shuffled(random) else this

// Playing, or about to once the network delivers; not while another app holds the audio.
private fun Player.wantsToPlay(): Boolean =
    playWhenReady &&
        playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
        (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

// The tracks after this one.
private fun Player.upcoming(): List<QueueEntry> =
    currentTimeline.let { timeline ->
        generateSequence(currentMediaItemIndex) { index ->
            timeline
                .getNextWindowIndex(
                    index,
                    Player.REPEAT_MODE_OFF,
                    false,
                ).takeIf { it != C.INDEX_UNSET }
        }.drop(1)
            .take(if (timeline.isEmpty) 0 else QUEUE_UPCOMING_LIMIT)
            .map { index ->
                getMediaItemAt(index).mediaMetadata.let {
                    QueueEntry(id = index.toLong(), title = it.title.toString(), subtitle = it.artist?.toString())
                }
            }.toList()
    }

// One value now, and one after each change media3 reports, on the main thread.
private fun Player.changes(): Flow<Unit> =
    callbackFlow {
        val listener =
            object : Player.Listener {
                override fun onEvents(
                    player: Player,
                    events: Player.Events,
                ) {
                    trySend(Unit)
                }
            }
        addListener(listener)
        trySend(Unit)
        awaitClose { removeListener(listener) }
    }.conflate()

private suspend fun connectToService(
    context: Context,
    onLost: () -> Unit,
): Player {
    val pending =
        MediaController
            .Builder(context, SessionToken(context, ComponentName(context, LibraryPlaybackService::class.java)))
            .setListener(
                object : MediaController.Listener {
                    override fun onDisconnected(controller: MediaController) = onLost()
                },
            ).buildAsync()
    return suspendCancellableCoroutine { continuation ->
        pending.addListener(
            {
                runCatching { pending.get() }
                    .onSuccess(continuation::resume)
                    .onFailure(continuation::resumeWithException)
            },
            ContextCompat.getMainExecutor(context),
        )
        continuation.invokeOnCancellation { MediaController.releaseFuture(pending) }
    }
}

internal data class TrackCover(
    val primary: String?,
    val fallback: String?,
    val embedded: ByteArray?,
) {
    suspend fun load(fetch: suspend (String) -> ImageBitmap?): ImageBitmap? =
        primary?.let { fetch(it) }
            ?: embedded?.takeIf { it.size <= MAX_COVER_BYTES }?.let { withContext(Dispatchers.IO) { decodeCover(it) } }
            ?: fallback?.takeUnless { it == primary }?.let { fetch(it) }
}

internal suspend fun loadCover(url: String): ImageBitmap? =
    withContext(Dispatchers.IO) {
        runCatchingUnlessCancelled(onFailure = { Log.w(TAG, "cover not loaded: ${it.javaClass.simpleName}") }) {
            HttpClients.lan
                .newCall(
                    Request
                        .Builder()
                        .url(url)
                        .header("User-Agent", libraryUserAgent)
                        .build(),
                ).awaitUse { response ->
                    val source = response.body.source()
                    if (!response.isSuccessful || source.request(MAX_COVER_BYTES + 1)) return@awaitUse null
                    decodeCover(source.readByteArray())
                }
        }.getOrNull()
    }

private fun decodeCover(bytes: ByteArray): ImageBitmap? {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
    val options =
        BitmapFactory.Options().apply {
            inSampleSize = Integer.highestOneBit(max(1, max(size.outWidth, size.outHeight) / COVER_PX))
        }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}
