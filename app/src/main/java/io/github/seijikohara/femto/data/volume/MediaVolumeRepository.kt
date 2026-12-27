package io.github.seijikohara.femto.data.volume

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart

private const val TAG = "MediaVolume"

/**
 * The media volume as the dock shows it. [adjustable] is false where Android cannot change it, as on a head unit whose
 * own amplifier sets the volume.
 */
internal data class MediaVolume(
    val percent: Int,
    val muted: Boolean,
    val adjustable: Boolean = true,
)

/** One press of the dock's volume panel. */
internal enum class VolumeStep { UP, DOWN, TOGGLE_MUTE }

/** Reads and steps the volume music, video and guidance play at. */
internal class MediaVolumeRepository(
    private val context: Context,
) {
    private val audio: AudioManager = context.getSystemService(AudioManager::class.java)

    // A mute writes no setting the observer below hears of, so each step asks for a fresh reading itself.
    private val stepped =
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The volume now, then again after each [step] and each change made elsewhere, such as with a knob. */
    val volume: Flow<MediaVolume> =
        merge(stepped, volumeSettingChanges())
            .onStart { emit(Unit) }
            .map { read() }
            .distinctUntilChanged()

    fun step(step: VolumeStep) {
        try {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction(step), 0)
        } catch (e: SecurityException) {
            // Do Not Disturb can refuse a change; the reading below then shows the volume as it stayed.
            Log.w(TAG, "volume change refused", e)
        }
        stepped.tryEmit(Unit)
    }

    private fun direction(step: VolumeStep): Int =
        when (step) {
            VolumeStep.UP -> {
                AudioManager.ADJUST_RAISE
            }

            VolumeStep.DOWN -> {
                AudioManager.ADJUST_LOWER
            }

            VolumeStep.TOGGLE_MUTE -> {
                val muted = audio.isStreamMute(AudioManager.STREAM_MUSIC)
                if (muted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE
            }
        }

    private fun read(): MediaVolume {
        val min = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        val steps = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) - min
        val level = audio.getStreamVolume(AudioManager.STREAM_MUSIC) - min
        return MediaVolume(
            percent = if (steps > 0) (level * 100 / steps).coerceIn(0, 100) else 0,
            muted = audio.isStreamMute(AudioManager.STREAM_MUSIC),
            adjustable = !audio.isVolumeFixed && steps > 0,
        )
    }

    // Android keeps each stream's volume in the system settings, under a name of its own per output.
    private fun volumeSettingChanges(): Flow<Unit> =
        callbackFlow {
            val observer =
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        trySend(Unit)
                    }
                }
            context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
            awaitClose { context.contentResolver.unregisterContentObserver(observer) }
        }
}
