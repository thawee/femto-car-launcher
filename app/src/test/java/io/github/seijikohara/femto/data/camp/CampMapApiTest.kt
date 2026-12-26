package io.github.seijikohara.femto.data.camp

import io.github.seijikohara.femto.testfixtures.loopbackUrl
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

@RunWith(RobolectricTestRunner::class)
class CampMapApiTest {
    @get:Rule
    val server = MockWebServer()

    private suspend fun answer(response: MockResponse): CampMapResult {
        server.enqueue(response)
        return CampMapApi(OkHttpClient(), baseUrl = server.loopbackUrl("/"), nowMs = { 7 }).read("abc")
    }

    @Test
    fun `a public map is read by its id`() =
        runTest {
            val result = assertIs<CampMapResult.Read>(answer(MockResponse().setBody(CAMPS_KML)))

            assertEquals("Van camps", result.map.name)
            assertEquals("/maps/d/kml?mid=abc&forcekml=1", server.takeRequest().path)
        }

    @Test
    fun `a refusal says the map is not public, anything else that it was not read`() =
        runTest {
            assertEquals(CampMapResult.NotPublic, answer(MockResponse().setResponseCode(403)))
            assertEquals(CampMapResult.NotPublic, answer(MockResponse().setResponseCode(404)))
            assertEquals(CampMapResult.Failed, answer(MockResponse().setResponseCode(500)))
            assertEquals(CampMapResult.Failed, answer(MockResponse().setBody("<html></html>")))
        }
}
