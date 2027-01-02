package io.github.seijikohara.femto.data.music.library

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import io.github.seijikohara.femto.testfixtures.RecordingPlayer
import io.github.seijikohara.femto.testfixtures.httpPlaybackError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RetryTransientPlaybackTest {
    private val error = PlaybackException(null, null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
    private val recording = RecordingPlayer(playWhenReady = true, playerError = error)

    @Test
    fun `a transient outage retries the same item at most three times`() =
        runTest {
            val recovery = RetryTransientPlayback(recording.player, this)
            repeat(4) { attempt ->
                recovery.onPlayerError(error)
                advanceTimeBy(1_000L shl attempt)
                runCurrent()
            }
            assertEquals(3, recording.callNames.count { it == "prepare" })
            assertEquals(0, recording.callNames.count { it == "seekToNextMediaItem" })
        }

    @Test
    fun `a busy server retries the current track but rejected credentials do not`() =
        runTest {
            for (status in listOf(408, 429, 500, 502, 503, 504, 401, 403, 404, 410)) {
                val failure = httpPlaybackError(status)
                val player = RecordingPlayer(playWhenReady = true, playerError = failure)
                RetryTransientPlayback(player.player, this).onPlayerError(failure)
                advanceTimeBy(1_001)
                assertEquals(status !in setOf(401, 403, 404, 410), "prepare" in player.callNames, "HTTP $status")
            }
        }

    @Test
    fun `the last retry waits for a returning hotspot`() =
        runTest {
            val link = CompletableDeferred<Unit>()
            val recovery = RetryTransientPlayback(recording.player, this) { link.await() }
            repeat(3) { attempt ->
                recovery.onPlayerError(error)
                advanceTimeBy((1_000L shl attempt) + 1)
            }
            advanceTimeBy(12_000)
            assertEquals(2, recording.callNames.count { it == "prepare" })
            link.complete(Unit)
            runCurrent()
            assertEquals(3, recording.callNames.count { it == "prepare" })
        }

    @Test
    fun `a late hotspot cannot restart music after timeout or a source switch`() =
        runTest {
            for (switch in listOf(true, false)) {
                val link = CompletableDeferred<Unit>()
                val player = RecordingPlayer(playWhenReady = true, playerError = error)
                val recovery = RetryTransientPlayback(player.player, this) { link.await() }
                repeat(3) { attempt ->
                    recovery.onPlayerError(error)
                    advanceTimeBy((1_000L shl attempt) + 1)
                }
                if (switch) {
                    recovery.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                } else {
                    advanceTimeBy(31_000)
                }
                link.complete(Unit)
                runCurrent()
                assertEquals(2, player.callNames.count { it == "prepare" })
            }
        }

    @Test
    fun `pausing during recovery cancels the pending retry`() =
        runTest {
            val recovery = RetryTransientPlayback(recording.player, this)
            recovery.onPlayerError(error)
            recording.playWhenReady = false
            recovery.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(0, recording.callNames.count { it == "prepare" })
        }

    @Test
    fun `a later track choice cancels recovery of the previous item`() =
        runTest {
            val recovery = RetryTransientPlayback(recording.player, this)
            recovery.onPlayerError(error)
            recovery.onMediaItemTransition(null, Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(0, recording.callNames.count { it == "prepare" })
        }

    @Test
    fun `file and decoder failures are left to the existing skip policy`() =
        runTest {
            RetryTransientPlayback(recording.player, this).onPlayerError(
                PlaybackException(null, null, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED),
            )
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(0, recording.callNames.count { it == "prepare" })
        }

    @Test
    fun `successful playback gives the next interruption a fresh retry budget`() =
        runTest {
            val recovery = RetryTransientPlayback(recording.player, this)
            repeat(3) { attempt ->
                recovery.onPlayerError(error)
                advanceTimeBy(1_000L shl attempt)
                runCurrent()
            }
            recovery.onIsPlayingChanged(true)
            recovery.onPlayerError(error)
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(4, recording.callNames.count { it == "prepare" })
        }
}
