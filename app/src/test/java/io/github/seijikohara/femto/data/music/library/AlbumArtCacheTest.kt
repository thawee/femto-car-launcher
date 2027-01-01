package io.github.seijikohara.femto.data.music.library

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

@RunWith(RobolectricTestRunner::class)
class AlbumArtCacheTest {
    private fun image(size: Int = 4) = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).asImageBitmap()

    @Test
    fun `a failed cover is retried and a successful cover expires`() =
        runTest {
            var calls = 0
            var time = 0L
            val cache = AlbumArtCache({ if (++calls == 1) null else image() }, { time })
            assertNull(cache.load("album"))
            val bitmap = assertNotNull(cache.load("album"))
            time = 599_999L
            assertSame(bitmap, cache.load("album"))
            assertEquals(2, calls)
            time++
            assertNotNull(cache.load("album"))
            assertEquals(3, calls)
        }

    @Test
    fun `decoded bytes evict the least recent album and oversized art bypasses the cache`() =
        runTest {
            val fetched = mutableListOf<String>()
            val cache =
                AlbumArtCache(
                    fetch = {
                        fetched.add(it)
                        image(if (it == "large") 16 else 4)
                    },
                    maxBytes = 128,
                )
            for (url in listOf("a", "b", "a", "c", "large", "a", "b")) assertNotNull(cache.load(url))
            assertEquals(listOf("a", "b", "c", "large", "b"), fetched)
        }

    @Test
    fun `a duplicate fallback does not request a missing thumbnail twice`() =
        runTest {
            var calls = 0
            val track = TrackCover("album", "album", null)
            assertNull(
                track.load {
                    calls++
                    null
                },
            )
            assertEquals(1, calls)
        }
}
