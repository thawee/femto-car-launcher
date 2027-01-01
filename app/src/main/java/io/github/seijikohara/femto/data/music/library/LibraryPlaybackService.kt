package io.github.seijikohara.femto.data.music.library

import android.app.PendingIntent
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun libraryHttp() = DefaultHttpDataSource.Factory().setUserAgent(libraryUserAgent)

// Start with half a second of audio. Keep enough compressed data for short hotspot dropouts,
// and wait for a larger cushion after a stall to avoid repeatedly stopping and starting.
@androidx.annotation.OptIn(UnstableApi::class)
private fun libraryBuffer() =
    DefaultLoadControl
        .Builder()
        .setBufferDurationsMsForStreaming(50_000, 60_000, 500, 4_000)
        .setTargetBufferBytes(24 * 1024 * 1024)
        .build()

// A whole album of files this device cannot decode must not run through the folder at full speed.
private const val MAX_SKIPS_IN_A_ROW = 5

/**
 * Plays the library's tracks, and keeps playing while another app is in front: media3 raises the media notification
 * and the foreground state while the player plays, and answers the steering wheel's media buttons through the session.
 *
 * Audio focus is the player's own: a call or another player pauses it, and a spoken direction turns it down. No wake
 * lock, for the reason ExoVideoPlayer gives: an in-car display stays awake while it is on.
 */
internal class LibraryPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val recoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @androidx.annotation.OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player =
            ExoPlayer
                .Builder(this)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(
                        DataSource.Factory {
                            libraryHttp()
                                .setDefaultRequestProperties(mapOf("transferMode.dlna.org" to "Streaming"))
                                .createDataSource()
                        },
                    ),
                ).setLoadControl(libraryBuffer())
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    true,
                ).setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NONE)
                .build()
        player.addListener(PlaybackHealthListener(player))
        player.addListener(SkipUnplayable(player))
        player.addListener(RetryTransientPlayback(player, recoveryScope))
        session =
            MediaSession
                .Builder(this, player)
                .setBitmapLoader(
                    DataSourceBitmapLoader
                        .Builder(
                            this,
                        ).setDataSourceFactory { libraryHttp().createDataSource() }
                        .setMaximumOutputDimension(512)
                        .build(),
                ).setCallback(LocalFilesOnly)
                .apply { launcherIntent()?.let(::setSessionActivity) }
                .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        recoveryScope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private fun launcherIntent(): PendingIntent? =
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
}

/** Retry a short hotspot interruption without changing tracks or overriding a later pause. */
internal class RetryTransientPlayback(
    private val player: Player,
    private val scope: CoroutineScope,
) : Player.Listener {
    private var attempts = 0
    private var retry: Job? = null

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) attempts = 0
    }

    override fun onPlayWhenReadyChanged(
        playWhenReady: Boolean,
        reason: Int,
    ) {
        if (!playWhenReady) retry?.cancel()
    }

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        retry?.cancel()
        attempts = 0
    }

    override fun onPlayerError(error: PlaybackException) {
        retry?.cancel()
        if (!player.playWhenReady || attempts >= 3 ||
            error.errorCode !in setOf(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            )
        ) {
            return
        }
        val item = player.currentMediaItem
        val waitMs = 1_000L shl attempts++
        retry = scope.launch {
            delay(waitMs)
            if (player.playWhenReady && player.currentMediaItem == item && player.playerError != null) {
                player.prepare()
            }
        }
    }
}

// A controller hands over an item without the address to play, by media3's design: it is put back here, from the
// request the item carries, and only when it is a server of the local network.
private object LocalFilesOnly : MediaSession.Callback {
    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(mediaItems.mapNotNull(::playableItemOrNull))
}

internal fun playableItemOrNull(item: MediaItem): MediaItem? =
    item.requestMetadata.mediaUri
        ?.takeIf { it.scheme == "http" && isLocalAddress(it.host.orEmpty()) }
        ?.let { item.buildUpon().setUri(it).build() }

private val LocalAddress =
    Regex("""(10\.\d+|192\.168|172\.(1[6-9]|2\d|3[01])|169\.254|127\.0)\.\d+\.\d+""")

internal fun isLocalAddress(host: String): Boolean = LocalAddress.matches(host)

/**
 * Goes on with the next track when one cannot be decoded, a few times in a row at most. A track that cannot be fetched
 * is different: the phone is out of reach, so the player stops there and Play tries the same track again.
 */
internal class SkipUnplayable(
    private val player: Player,
) : Player.Listener {
    private var skipped = 0

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) skipped = 0
    }

    override fun onPlayerError(error: PlaybackException) {
        if (error.isAboutTheFile() && player.hasNextMediaItem() && skipped < MAX_SKIPS_IN_A_ROW) {
            skipped++
            player.seekToNextMediaItem()
            player.prepare()
        }
    }
}

// The parsing and decoding ranges of PlaybackException's codes, and a server that is there but refuses the file, such as
// one that was deleted since the list was read.
private fun PlaybackException.isAboutTheFile(): Boolean =
    errorCode in 3000..4999 || errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS

internal fun LibraryEntry.Track.toMediaItem(): MediaItem =
    MediaItem
        .Builder()
        .setMediaId(id)
        .setRequestMetadata(
            MediaItem.RequestMetadata
                .Builder()
                .setMediaUri(url.toUri())
                .build(),
        ).setMediaMetadata(
            MediaMetadata
                .Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(artUrl?.toUri())
                .build(),
        ).build()
