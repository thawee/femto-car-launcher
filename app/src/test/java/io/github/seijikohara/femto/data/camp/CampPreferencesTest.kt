package io.github.seijikohara.femto.data.camp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class CampPreferencesTest {
    // One test method: the store is a process-wide singleton, which a second method would find filled.
    @Test
    fun links_and_checklist_persist_change_and_go() =
        runTest {
            val store = CampPreferences(ApplicationProvider.getApplicationContext<Context>())
            assertNull(store.checklist.first())

            store.saveLink(null, "North", "https://example.com/north")
            store.saveLink(null, "South", "https://example.com/south")
            val (north, south) = store.links.first()
            store.saveLink(north.id, "Far north", north.url)
            store.deleteLink(south.id)
            assertEquals(listOf(north.copy(name = "Far north")), store.links.first())

            // A deleted link's id is not used again.
            store.saveLink(null, "West", "https://example.com/west")
            assertEquals(
                south.id + 1,
                store.links
                    .first()
                    .last()
                    .id,
            )

            store.setChecklist(emptyList())
            assertEquals(emptyList(), store.checklist.first())
        }

    @Test
    fun a_pasted_share_gives_its_address() {
        assertEquals(
            "https://maps.app.goo.gl/abc",
            campLinkUrlOrNull("Camps in the north\nhttps://maps.app.goo.gl/abc"),
        )
        assertNull(campLinkUrlOrNull("http://example.com"))
        assertNull(campLinkUrlOrNull("no link here"))
    }
}
