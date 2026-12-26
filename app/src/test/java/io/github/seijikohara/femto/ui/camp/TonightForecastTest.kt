package io.github.seijikohara.femto.ui.camp

import io.github.seijikohara.femto.data.weather.HourlyForecast
import io.github.seijikohara.femto.data.weather.WeatherCode
import org.junit.Test
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TonightForecastTest {
    private fun hours(
        from: Int,
        count: Int = 24,
        rainAt: Int? = null,
    ) = List(count) { index ->
        val hour = (from + index) % 24
        HourlyForecast(
            time = LocalTime.of(hour, 0),
            tempC = hour.toDouble(),
            code = WeatherCode.CLEAR,
            precipitationMm = if (hour == rainAt) 2.5 else 0.0,
            windMs = 10.0 - hour / 10.0,
        )
    }

    @Test
    fun `by day it reads the coming night only`() {
        val tonight = tonightOrNull(hours(from = 10, rainAt = 22))
        assertEquals(TonightForecast(lowC = 0.0, windMs = 10.0, rainFrom = LocalTime.of(22, 0), rainMm = 2.5), tonight)
    }

    @Test
    fun `rain in the day is not rain at night`() {
        assertNull(tonightOrNull(hours(from = 10, rainAt = 12))?.rainFrom)
    }

    @Test
    fun `before dawn it reads what is left of this night, not the next one`() {
        assertEquals(3.0, tonightOrNull(hours(from = 3))?.lowC)
    }

    @Test
    fun `without a night hour there is nothing to say`() {
        assertNull(tonightOrNull(hours(from = 10, count = 5)))
    }
}
