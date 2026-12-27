package io.github.seijikohara.femto.data.volume

import android.app.Application
import android.media.AudioManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class MediaVolumeRepositoryTest {
    private val application: Application = ApplicationProvider.getApplicationContext()
    private val audio = application.getSystemService(AudioManager::class.java)
    private val repository = MediaVolumeRepository(application)

    @Before
    fun setUp() {
        shadowOf(audio).setStreamMaxVolume(20)
        shadowOf(audio).setStreamVolume(8)
    }

    @Test
    fun `the volume is the media stream's share of its range`() =
        runTest { assertEquals(MediaVolume(percent = 40, muted = false), repository.volume.first()) }

    @Test
    fun `a step moves the media stream and is read back`() =
        runTest {
            repository.volume.test {
                assertEquals(40, awaitItem().percent)
                repository.step(VolumeStep.UP)
                assertEquals(45, awaitItem().percent)
                repository.step(VolumeStep.DOWN)
                assertEquals(40, awaitItem().percent)
            }
        }

    @Test
    fun `mute keeps the level and a second press brings the sound back`() =
        runTest {
            repository.volume.test {
                assertFalse(awaitItem().muted)
                repository.step(VolumeStep.TOGGLE_MUTE)
                assertTrue(awaitItem().muted)
                repository.step(VolumeStep.TOGGLE_MUTE)
                assertEquals(MediaVolume(percent = 40, muted = false), awaitItem())
            }
        }

    @Test
    fun `a change made with a knob shows without a press here`() =
        runTest {
            repository.volume.test {
                awaitItem()
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, 10, 0)
                application.contentResolver.notifyChange(Settings.System.getUriFor("volume_music_speaker"), null)
                shadowOf(application.mainLooper).idle()
                assertEquals(50, awaitItem().percent)
            }
        }

    @Test
    fun `a media stream without a range reads as not adjustable`() =
        runTest {
            shadowOf(audio).setStreamMaxVolume(0)
            assertFalse(repository.volume.first().adjustable)
        }
}
