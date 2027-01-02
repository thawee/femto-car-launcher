package io.github.seijikohara.femto.data.display

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VehicleMarkerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun presetsHaveDistinctArtworkAndOlderPreferencesUseTheCampervan() {
        assertEquals(VehicleMarker.Campervan, VehicleMarker.fromPreference(null))
        assertEquals(VehicleMarker.Campervan, VehicleMarker.fromPreference("unknown"))
        assertEquals(VehicleMarker.Arrow, VehicleMarker.fromPreference("arrow"))
        assertEquals("", VehicleMarker.Arrow.png(context))
        assertNotEquals(VehicleMarker.Car.png(context), VehicleMarker.Campervan.png(context))
    }

    @Test
    fun photoPersistsAsASquareThumbnailUntilReplaced() =
        runTest {
            val file = File(context.cacheDir, "wide.png")
            val bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val photo = assertNotNull(VehicleMarker.importPhotoOrNull(context, Uri.fromFile(file)))
            val store = DisplayPreferences(context)
            store.setVehicleMarker(photo)
            val saved = assertIs<VehicleMarker.Photo>(DisplayPreferences(context).settings.first().vehicleMarker)
            assertEquals(photo, saved)
            assertEquals("photo", saved.toString())
            val thumbnail = assertNotNull(saved.bitmapOrNull(context))
            assertEquals(120, thumbnail.width)
            assertEquals(120, thumbnail.height)
            store.setVehicleMarker(VehicleMarker.Campervan)
            assertEquals(VehicleMarker.Campervan, store.settings.first().vehicleMarker)
        }

    @Test
    fun unreadableDocumentOrDamagedThumbnailDoesNotCrashTheMap() {
        val uri = Uri.fromFile(File(context.cacheDir, "missing.png"))
        assertNull(VehicleMarker.importPhotoOrNull(context, uri))
        assertEquals("", VehicleMarker.fromPreference("iVBORw0KGgo=").png(context))
    }
}
