package io.github.seijikohara.femto.data.camp

import io.github.seijikohara.femto.testfixtures.FakeCampStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

private const val ID = "1jyj0dAarOk0NwmbD5wc"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CampMapsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val store = FakeCampStore()
    private var now = 1_000_000L
    private var reads = 0
    private var answer: (Long) -> CampMapResult = { CampMapResult.Read(mapOf("River")) }

    private fun mapOf(vararg names: String) = CampMap("Camps", names.map { CampMapPlace(it, 18.0, 99.0) }, now)

    private suspend fun link() = store.saveLink(null, "", "https://www.google.com/maps/d/viewer?mid=$ID")

    private fun TestScope.maps() =
        CampMaps(
            dir = folder.root,
            links = store.links,
            read = {
                reads++
                answer(now)
            },
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
            nowMs = { now },
        )

    private fun CampMaps.names() =
        maps.value[ID]
            ?.map
            ?.places
            ?.map { it.name }

    @Test
    fun `a map is read again only once it is old enough, and replaced whole`() =
        runTest {
            link()
            val maps = maps()
            maps.refresh(1.hours)
            assertEquals(listOf("River"), maps.names())

            answer = { CampMapResult.Read(mapOf("Lake", "Hill")) }
            now += 1.hours.inWholeMilliseconds - 1
            maps.refresh(1.hours)
            assertEquals(1, reads)

            now += 1
            maps.refresh(1.hours)
            assertEquals(listOf("Lake", "Hill"), maps.names())
        }

    @Test
    fun `without internet the kept places show after a restart`() =
        runTest {
            link()
            maps().refresh(1.hours)
            now += 2.hours.inWholeMilliseconds
            answer = { CampMapResult.Failed }

            val restarted = maps()
            restarted.refresh(1.hours)

            assertEquals(listOf("River"), restarted.names())
            assertEquals(CampMapProblem.UNREACHABLE, restarted.maps.value[ID]?.problem)
        }

    @Test
    fun `a map made private keeps its last places and says so`() =
        runTest {
            link()
            val maps = maps()
            maps.refresh(1.hours)
            now += 2.hours.inWholeMilliseconds
            answer = { CampMapResult.NotPublic }
            maps.refresh(1.hours)

            assertEquals(listOf("River"), maps.names())
            assertEquals(CampMapProblem.NOT_PUBLIC, maps.maps.value[ID]?.problem)
        }

    @Test
    fun `deleting the link deletes its places from the device`() =
        runTest {
            link()
            val maps = maps()
            maps.refresh(1.hours)
            assertEquals(1, folder.root.list()?.size)

            store.deleteLink(1)
            maps.refresh(1.hours)

            assertTrue(maps.maps.value.isEmpty())
            assertEquals(0, folder.root.list()?.size)
        }

    @Test
    fun `other links are never read`() =
        runTest {
            store.saveLink(null, "North", "https://maps.app.goo.gl/abc")
            maps().refresh(1.hours)
            assertEquals(0, reads)
        }
}
