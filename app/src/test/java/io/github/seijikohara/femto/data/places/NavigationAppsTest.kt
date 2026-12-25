package io.github.seijikohara.femto.data.places

import android.app.Application
import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.testfixtures.installGeoMapsApp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class NavigationAppsTest {
    private val application: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `apps without a geo handler and the launcher are not offered`() {
        shadowOf(application.packageManager).addActivityIfNotPresent(
            ComponentName("com.example.music", "com.example.music.PlayerActivity"),
        )

        assertEquals(emptyList(), application.navigationApps())
    }

    @Test
    fun `compatible apps without launcher icons are sorted by label`() {
        application.installGeoMapsApp("com.example.navigator", "Navigator")
        application.installGeoMapsApp()

        assertEquals(
            listOf(
                NavigationApp("com.example.maps", "Maps"),
                NavigationApp("com.example.navigator", "Navigator"),
            ),
            application.navigationApps(),
        )
    }

    @Test
    fun `a geo activity that other apps cannot launch is not offered`() {
        val maps = application.installGeoMapsApp()
        shadowOf(application.packageManager).addActivityIfNotPresent(maps).exported = false

        assertEquals(emptyList(), application.navigationApps())
    }
}
