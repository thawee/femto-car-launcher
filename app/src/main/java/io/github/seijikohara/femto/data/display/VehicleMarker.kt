package io.github.seijikohara.femto.data.display

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.util.Base64
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import io.github.seijikohara.femto.R
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/** Only a small, metadata-free thumbnail survives the picker grant. Never log its contents. */
internal sealed class VehicleMarker(
    val kind: String,
) {
    data object Campervan : VehicleMarker("campervan")

    data object Car : VehicleMarker("car")

    data object Arrow : VehicleMarker("arrow")

    data class Photo(
        val encoded: String,
    ) : VehicleMarker("photo") {
        override fun toString(): String = kind
    }

    val preference: String
        get() = if (this is Photo) encoded else kind

    fun png(context: Context): String = bitmapOrNull(context)?.encodePng().orEmpty()

    fun bitmapOrNull(context: Context): Bitmap? =
        when (this) {
            Arrow -> {
                null
            }

            is Photo -> {
                decodeThumbnail(encoded)
            }

            Campervan, Car -> {
                val icon = if (this == Car) R.drawable.map_car else R.drawable.map_campervan
                checkNotNull(ResourcesCompat.getDrawable(context.resources, icon, context.theme)).toBitmap(SIZE, SIZE)
            }
        }

    companion object {
        private const val SIZE = 120
        private const val MAX_ENCODED_LENGTH = 90000
        private const val PNG_PREFIX = "iVBORw0KGgo"

        fun fromPreference(value: String?): VehicleMarker =
            when {
                value == Car.kind -> Car
                value == Arrow.kind -> Arrow
                value != null && value.length <= MAX_ENCODED_LENGTH && value.startsWith(PNG_PREFIX) -> Photo(value)
                else -> Campervan
            }

        fun importPhotoOrNull(
            context: Context,
            uri: Uri,
        ): Photo? =
            try {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                val thumbnail = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    // Bound both dimensions even for panoramic or malformed input.
                    val width = info.size.width
                    val height = info.size.height
                    val scale = minOf(SIZE.toDouble() / minOf(width, height), 4.0 * SIZE / maxOf(width, height))
                    val w = (width * scale).roundToInt().coerceAtLeast(1)
                    val h = (height * scale).roundToInt().coerceAtLeast(1)
                    val side = minOf(w, h)
                    val x = (w - side) / 2
                    val y = (h - side) / 2
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetSize(w, h)
                    decoder.crop = Rect(x, y, x + side, y + side)
                }
                thumbnail.encodePng().takeIf { it.length <= MAX_ENCODED_LENGTH }?.let(::Photo)
            } catch (_: IOException) {
                null
            } catch (_: RuntimeException) {
                // The document provider can disappear or revoke access during the read.
                null
            }

        private fun decodeThumbnail(encoded: String): Bitmap? {
            val bytes = try {
                Base64.decode(encoded, Base64.NO_WRAP)
            } catch (_: IllegalArgumentException) {
                return null
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..SIZE || bounds.outHeight != bounds.outWidth) return null
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }

        private fun Bitmap.encodePng(): String =
            ByteArrayOutputStream().use { output ->
                check(compress(Bitmap.CompressFormat.PNG, 100, output))
                Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            }
    }
}
