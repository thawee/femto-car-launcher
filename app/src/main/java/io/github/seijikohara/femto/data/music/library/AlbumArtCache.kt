package io.github.seijikohara.femto.data.music.library

import android.os.SystemClock
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap

private const val COVER_LIFETIME_MS = 10 * 60 * 1000L

/** Reuse decoded album images within a session. LAN servers can reuse a URL after a library update. */
internal class AlbumArtCache(
    private val fetch: suspend (String) -> ImageBitmap?,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
    private val maxBytes: Int = 8 * 1024 * 1024,
) {
    private data class Cover(
        val bitmap: ImageBitmap,
        val bytes: Int,
        val loadedAt: Long,
    )

    private val covers =
        object : LruCache<String, Cover>(maxBytes) {
            override fun sizeOf(
                key: String,
                value: Cover,
            ): Int = value.bytes
        }

    suspend fun load(url: String): ImageBitmap? {
        covers.get(url)?.let {
            if (nowMs() - it.loadedAt < COVER_LIFETIME_MS) return it.bitmap
            covers.remove(url)
        }
        val bitmap = fetch(url) ?: return null
        val bytes = bitmap.asAndroidBitmap().allocationByteCount
        if (bytes in 1..maxBytes) covers.put(url, Cover(bitmap, bytes, nowMs()))
        return bitmap
    }
}
