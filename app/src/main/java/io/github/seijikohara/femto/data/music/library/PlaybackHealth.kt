package io.github.seijikohara.femto.data.music.library

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player

internal data class PlaybackCounts(
    val stalls: Int = 0,
    val failures: Int = 0,
    val recoveryMs: Long? = null,
)

// One tracker per player, with counters retained across service restarts in this process.
internal class PlaybackHealth(
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var wasPlaying = false
    private var failedAt: Long? = null

    fun reset() {
        wasPlaying = false
        failedAt = null
    }

    fun playing(counts: PlaybackCounts): PlaybackCounts {
        wasPlaying = true
        val start = failedAt ?: return counts
        failedAt = null
        return counts.copy(recoveryMs = clockMs() - start)
    }

    fun buffering(counts: PlaybackCounts): PlaybackCounts {
        if (!wasPlaying) return counts
        wasPlaying = false
        return counts.copy(stalls = counts.stalls + 1)
    }

    fun failed(
        counts: PlaybackCounts,
        requested: Boolean,
    ): PlaybackCounts {
        wasPlaying = false
        if (requested && failedAt == null) failedAt = clockMs()
        return counts.copy(failures = counts.failures + 1)
    }
}

internal class PlaybackHealthListener(
    private val player: Player,
) : Player.Listener {
    private val tracker = PlaybackHealth()

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) = tracker.reset()

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK ||
            reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
        ) {
            tracker.reset()
        }
    }

    override fun onPlayWhenReadyChanged(
        playWhenReady: Boolean,
        reason: Int,
    ) {
        if (!playWhenReady) tracker.reset()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_BUFFERING && player.playWhenReady) counts = tracker.buffering(counts)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) counts = tracker.playing(counts)
    }

    override fun onPlayerError(error: PlaybackException) {
        counts = tracker.failed(counts, player.playWhenReady)
    }

    companion object {
        @Volatile
        var counts = PlaybackCounts()
            private set
    }
}
