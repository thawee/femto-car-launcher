package io.github.seijikohara.femto.data.music

import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

private const val TAG = "ExternalMusicControls"

/** Controls for the selected app's browser session, available without notification-listener access. */
internal interface ExternalMusicControls {
    val isPlaying: Boolean

    /** Platform sessions support playback, seek and queue commands; shuffle and repeat need media3. */
    fun send(command: MusicCommand)

    fun pause()
}

/** Binding is silent, and a package change immediately stops exposing the previous app's controls. */
@Composable
internal fun rememberExternalMusicControls(packageName: String?): ExternalMusicControls? {
    val context = LocalContext.current.applicationContext
    val state = remember(context, packageName) { mutableStateOf<ExternalMusicControls?>(null) }
    DisposableEffect(context, packageName) {
        var controls: ConnectedExternalMusicControls? = null
        var browser: BrowserConnection? = null
        var disposed = false

        fun release() {
            controls?.release()
            controls = null
            browser?.disconnect()
            browser = null
            state.value = null
        }

        browser =
            packageName?.takeIf(String::isNotBlank)?.let { selected ->
                connectMusicBrowser(
                    context = context,
                    packageName = selected,
                    onConnected = { controller ->
                        if (!disposed) {
                            ConnectedExternalMusicControls(controller, selected, ::release).also {
                                controls = it
                                it.observe()
                                state.value = it
                            }
                        }
                    },
                    onLost = ::release,
                )
            }
        onDispose {
            disposed = true
            release()
        }
    }
    return state.value
}

private class ConnectedExternalMusicControls(
    private val controller: MediaController,
    private val packageName: String,
    private val onLost: () -> Unit,
) : ExternalMusicControls {
    private var active = true

    override var isPlaying by mutableStateOf(false)
        private set

    private val callback =
        object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                if (active) isPlaying = state.isPlaying()
            }

            override fun onSessionDestroyed() {
                if (active) onLost()
            }
        }

    fun observe() {
        check(controller.packageName == packageName)
        controller.registerCallback(callback, Handler(Looper.getMainLooper()))
        isPlaying = controller.playbackState.isPlaying()
    }

    fun release() {
        if (active) {
            active = false
            isPlaying = false
            runCatching { controller.unregisterCallback(callback) }.onFailure {
                Log.w(TAG, "callback not removed for $packageName: ${it.javaClass.simpleName}")
            }
        }
    }

    override fun send(command: MusicCommand) =
        dispatch {
            val transport = it.transportControls
            when (command) {
                MusicCommand.PlayPause -> {
                    if (it.playbackState.isPlaying()) transport.pause() else transport.play()
                }

                MusicCommand.SkipNext -> {
                    transport.skipToNext()
                }

                MusicCommand.SkipPrevious -> {
                    transport.skipToPrevious()
                }

                is MusicCommand.SeekTo -> {
                    transport.seekTo(command.positionMs)
                }

                is MusicCommand.SkipToQueueItem -> {
                    transport.skipToQueueItem(command.queueItemId)
                }

                MusicCommand.ToggleShuffle, MusicCommand.CycleRepeat -> {
                    return@dispatch
                }
            }
        }

    override fun pause() = dispatch { it.transportControls.pause() }

    private fun dispatch(command: (MediaController) -> Unit) {
        if (active) {
            runCatching {
                check(controller.packageName == packageName)
                command(controller)
            }.onFailure {
                Log.w(TAG, "control failed for $packageName: ${it.javaClass.simpleName}")
                onLost()
            }
        }
    }
}
