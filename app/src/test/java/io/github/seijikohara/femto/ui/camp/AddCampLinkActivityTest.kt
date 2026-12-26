package io.github.seijikohara.femto.ui.camp

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.camp.CampPreferences
import io.github.seijikohara.femto.testfixtures.stringRes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class AddCampLinkActivityTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `a shared list joins the camp links and the other app stays in front`() {
        val share =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "Camps in the north\nhttps://maps.app.goo.gl/shared")

        val activity = Robolectric.buildActivity(AddCampLinkActivity::class.java, share).create().get()

        assertTrue(activity.isFinishing)
        assertNull(shadowOf(activity).nextStartedActivity)
        awaitToast(stringRes(R.string.camp_shared_added))
        // The store is the process's, which other tests of it expect to find empty.
        runBlocking {
            val store = CampPreferences(context)
            val link = store.links.first().single { it.url == "https://maps.app.goo.gl/shared" }
            store.deleteLink(link.id)
            assertEquals("Camps in the north", link.name)
        }
    }

    // The store writes on its own thread and the toast returns to the main one.
    private fun awaitToast(text: String) {
        val end = System.nanoTime() + 5_000_000_000
        while (ShadowToast.getTextOfLatestToast() != text && System.nanoTime() < end) {
            Thread.sleep(10)
            ShadowLooper.idleMainLooper()
        }
        assertEquals(text, ShadowToast.getTextOfLatestToast())
    }
}
