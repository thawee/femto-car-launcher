package io.github.seijikohara.femto.data.weather

import io.github.seijikohara.femto.testfixtures.TEST_USER_AGENT
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AirQualityApiTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `parses current pm25 and rounds coordinates to four decimals`() =
        runTest {
            server.enqueue(MockResponse().setBody("""{"current":{"pm2_5":42.6}}"""))
            val api = AirQualityApi(OkHttpClient(), server.url("/").toString(), TEST_USER_AGENT)

            val value = api.pm25(18.788345, 98.981712)

            assertEquals(42.6, value)
            assertEquals(
                "/v1/air-quality?latitude=18.7883&longitude=98.9817&current=pm2_5",
                server.takeRequest().path,
            )
        }

    @Test
    fun `returns null on http error`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(503))
            val api = AirQualityApi(OkHttpClient(), server.url("/").toString(), TEST_USER_AGENT)

            assertNull(api.pm25(18.7883, 98.9817))
        }

    @Test
    fun `classifies pm25 warning bands`() {
        assertEquals(AirQualityBand.GOOD, airQualityBand(10.0))
        assertFalse(airQualityBand(10.0).isWarning)
        assertEquals(AirQualityBand.MODERATE, airQualityBand(28.0))
        assertFalse(airQualityBand(28.0).isWarning)
        assertEquals(AirQualityBand.POOR, airQualityBand(45.0))
        assertTrue(airQualityBand(45.0).isWarning)
        assertEquals(AirQualityBand.VERY_POOR, airQualityBand(72.0))
        assertTrue(airQualityBand(72.0).isWarning)
    }
}
