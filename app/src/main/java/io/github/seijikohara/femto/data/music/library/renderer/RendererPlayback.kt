package io.github.seijikohara.femto.data.music.library.renderer

import android.content.Context
import androidx.media3.common.Player
import io.github.seijikohara.femto.data.music.MusicSources
import io.github.seijikohara.femto.data.music.library.LibraryEntry
import io.github.seijikohara.femto.data.music.library.LibraryPlayer
import io.github.seijikohara.femto.data.music.library.toMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.math.roundToInt

/** Media3's controller belongs to the main thread. Stage a URI until Play, so browsing cannot steal audio focus. */
internal class RendererPlayback(
    app: Context,
    private val options: RendererOptions,
    private val link: WifiLink,
) {
    private val library = LibraryPlayer.shared.get(app)
    private val sources = MusicSources(app)
    private var pending: RendererCommand.SetUri? = null
    private var position = 0L
    private val metadata = mutableMapOf<String, String>()
    private var next: RendererCommand.SetNextUri? = null
    private var muted = false
    private var gain = 100

    suspend fun state(): RendererState =
        withContext(Dispatchers.Main.immediate) {
            val player = library.activePlayer
            val staged = pending
            val item = player?.currentMediaItem
            val uri = staged?.uri ?: item
                ?.requestMetadata
                ?.mediaUri
                ?.toString()
                .orEmpty()
            val after = if (staged != null) {
                next?.uri.orEmpty()
            } else {
                player
                    ?.nextMediaItemIndex
                    ?.takeIf { it >= 0 }
                    ?.let {
                        player
                            .getMediaItemAt(it)
                            .requestMetadata.mediaUri
                            ?.toString()
                    }.orEmpty()
            }
            RendererState(
                uri = uri,
                metadata = staged?.metadata ?: metadata[uri] ?: item
                    ?.mediaMetadata
                    ?.let {
                        RendererMedia(
                            uri,
                            it.title?.toString().orEmpty(),
                            it.artist?.toString(),
                            it.albumTitle?.toString(),
                            it.artworkUri?.toString(),
                        ).asDidl()
                    }.orEmpty(),
                nextUri = after,
                nextMetadata = metadata[after].orEmpty(),
                transportState = when {
                    uri.isEmpty() -> "NO_MEDIA_PRESENT"

                    staged != null || player == null || player.playbackState == Player.STATE_IDLE ||
                        player.playbackState == Player.STATE_ENDED -> "STOPPED"

                    !player.playWhenReady -> "PAUSED_PLAYBACK"

                    player.playbackState == Player.STATE_BUFFERING -> "TRANSITIONING"

                    else -> "PLAYING"
                },
                positionMs = if (staged != null) position else player?.currentPosition?.coerceAtLeast(0) ?: 0,
                durationMs = if (staged != null) {
                    staged.media.durationMs ?: 0
                } else {
                    player?.duration?.coerceAtLeast(0) ?: 0
                },
                volume = if (muted || player == null) gain else (player.volume * 100).roundToInt(),
                muted = muted,
            )
        }

    suspend fun close() {
        withContext(NonCancellable + Dispatchers.Main.immediate) {
            val player = library.activePlayer
            if (options.allowVolume && player != null && player.volume == 0f) {
                player.pause()
                player.volume = if (gain > 0) gain / 100f else 1f
            }
        }
    }

    private fun RendererMedia.track(): LibraryEntry.Track? {
        val url = uri.toHttpUrlOrNull() ?: return null
        if (url.scheme != "http" || !link.accepts(url.host) || url.host == link.address.hostAddress ||
            url.username.isNotEmpty() || url.password.isNotEmpty()
        ) {
            return null
        }
        val cover = artworkUri?.let(url::resolve)?.takeIf { it.scheme == "http" && it.host == url.host }
        return LibraryEntry.Track(uri, title, artist, album, uri, cover?.toString(), null)
    }

    suspend fun execute(action: RendererCommand): Boolean =
        withContext(Dispatchers.Main.immediate) {
            val player = library.activePlayer
            when (action) {
                is RendererCommand.SetUri -> {
                    if (action.uri.isNotEmpty() && action.media.track() == null) return@withContext false
                    if (!options.autoSwitch && sources.read() != null) return@withContext false
                    pending = action.takeIf { it.uri.isNotEmpty() }
                    position = 0
                    next = null
                    metadata.clear()
                    metadata[action.uri] = action.metadata
                    player?.pause()
                    if (pending == null) player?.clearMediaItems()
                }

                is RendererCommand.SetNextUri -> {
                    val track = action.media?.track()
                    if (action.media != null && track == null) return@withContext false
                    if (pending == null) {
                        if (player?.currentMediaItem == null) return@withContext false
                        val index = player.currentMediaItemIndex + 1
                        player.removeMediaItems(index, player.mediaItemCount)
                        if (track != null) player.addMediaItem(track.toMediaItem())
                        metadata.keys.retainAll(setOf(player.currentMediaItem?.mediaId))
                    }
                    if (pending != null) next?.let { metadata.remove(it.uri) }
                    next = action
                    if (track != null) metadata[action.uri] = action.metadata
                }

                RendererCommand.Play -> {
                    val external = sources.read() != null
                    if (external && !options.autoSwitch) return@withContext false
                    val staged = pending
                    if (staged != null) {
                        val tracks = listOfNotNull(staged.media.track(), next?.media?.track())
                        if (!library.playRemote(tracks, position)) return@withContext false
                        pending = null
                        next = null
                    } else {
                        if (player?.currentMediaItem == null) return@withContext false
                        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                        if (player.playbackState == Player.STATE_IDLE) player.prepare()
                        player.play()
                    }
                    if (external) sources.save(null)
                }

                RendererCommand.Pause -> {
                    player?.pause()
                }

                RendererCommand.Stop -> {
                    position = 0
                    player?.pause()
                    player?.seekTo(0)
                    player?.stop()
                }

                RendererCommand.Next -> {
                    if (player?.hasNextMediaItem() == true) player.seekToNextMediaItem() else return@withContext false
                }

                RendererCommand.Previous -> {
                    if (player != null) player.seekToPrevious() else return@withContext false
                }

                is RendererCommand.Seek -> {
                    if (pending != null) position = action.positionMs else player?.seekTo(action.positionMs)
                }

                is RendererCommand.SetVolume, is RendererCommand.SetMute -> {
                    if (!options.allowVolume || player == null) return@withContext false
                    if (action is RendererCommand.SetVolume) gain = action.volume
                    if (action is RendererCommand.SetMute) {
                        if (!muted) gain = (player.volume * 100).roundToInt()
                        muted = action.muted
                    }
                    player.volume = if (muted) 0f else gain / 100f
                }
            }
            true
        }
}
