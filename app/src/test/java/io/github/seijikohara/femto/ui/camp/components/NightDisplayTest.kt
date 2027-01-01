package io.github.seijikohara.femto.ui.camp.components

import android.app.Activity
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class NightDisplayTest {
    @Test
    fun sleep_restores_custom_brightness_and_an_existing_keep_awake_preference() {
        Robolectric.buildActivity(Activity::class.java).setup().use { controller ->
            val activity = controller.get()
            val view = View(activity).apply { keepScreenOn = true }
            val window = activity.window
            window.attributes = window.attributes.apply { screenBrightness = 0.6f }

            val restore = enterNightDisplay(view, window)
            assertEquals(0.01f, window.attributes.screenBrightness)
            assertTrue(view.keepScreenOn)

            restore()
            assertEquals(0.6f, window.attributes.screenBrightness)
            assertTrue(view.keepScreenOn)
        }
    }

    @Test
    fun sleep_restores_system_brightness_and_releases_its_keep_awake_request() {
        Robolectric.buildActivity(Activity::class.java).setup().use { controller ->
            val activity = controller.get()
            val view = View(activity)
            val window = activity.window
            window.attributes = window.attributes.apply { screenBrightness = -1f }

            val restore = enterNightDisplay(view, window)
            assertTrue(view.keepScreenOn)
            restore()

            assertEquals(-1f, window.attributes.screenBrightness)
            assertFalse(view.keepScreenOn)
        }
    }
}
