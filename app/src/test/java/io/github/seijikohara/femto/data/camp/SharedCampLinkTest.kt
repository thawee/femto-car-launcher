package io.github.seijikohara.femto.data.camp

import io.github.seijikohara.femto.testfixtures.FakeCampStore
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

class SharedCampLinkTest {
    private val store = FakeCampStore()

    private fun names() = store.links.value.map { it.name }

    @Test
    fun `the words before the link name it, then the subject, then nothing`() =
        runTest {
            store.addShared("Free \n camps\nhttps://maps.app.goo.gl/a", subject = "Unused")
            store.addShared("https://maps.app.goo.gl/b", subject = "Parks")
            store.addShared("https://maps.app.goo.gl/c", subject = "")

            assertEquals(listOf("Free camps", "Parks", ""), names())
        }

    @Test
    fun `the same link or the same map is added once`() =
        runTest {
            store.addShared("https://maps.app.goo.gl/a", subject = "")
            store.addShared("https://www.google.com/maps/d/viewer?mid=1jyj0dAarOk0NwmbD5wc", subject = "")

            assertEquals(SharedLinkOutcome.ALREADY_THERE, store.addShared("https://maps.app.goo.gl/a", ""))
            assertEquals(
                SharedLinkOutcome.ALREADY_THERE,
                store.addShared("https://www.google.com/maps/d/edit?mid=1jyj0dAarOk0NwmbD5wc", ""),
            )
            assertEquals(2, names().size)
        }

    @Test
    fun `text without a link and links past the limit are not added`() =
        runTest {
            assertEquals(SharedLinkOutcome.NO_LINK, store.addShared("Airport", subject = ""))
            repeat(MAX_CAMP_LINKS) { store.addShared("https://example.com/$it", subject = "") }

            assertEquals(SharedLinkOutcome.FULL, store.addShared("https://example.com/last", subject = ""))
            assertEquals(MAX_CAMP_LINKS, names().size)
        }
}
