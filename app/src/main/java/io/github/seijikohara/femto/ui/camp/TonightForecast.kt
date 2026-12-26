package io.github.seijikohara.femto.ui.camp

import io.github.seijikohara.femto.data.weather.HourlyForecast
import io.github.seijikohara.femto.ui.home.components.isWet
import java.time.LocalTime

private val NightStart: LocalTime = LocalTime.of(18, 0)
private val NightEnd: LocalTime = LocalTime.of(7, 0)

/**
 * The coming night at a glance: the lowest temperature, the strongest wind, and the first wet hour with the rain the
 * night brings. [windMs] is null where the forecast has no wind, [rainFrom] where the night stays dry.
 */
internal data class TonightForecast(
    val lowC: Double,
    val windMs: Double?,
    val rainFrom: LocalTime?,
    val rainMm: Double,
)

/**
 * Return the night in [hourly], which starts now: the hours from 18:00 to 07:00 ahead, or what is left of the night
 * when it has begun. Null when the hours reach no night.
 */
internal fun tonightOrNull(hourly: List<HourlyForecast>): TonightForecast? {
    val night = hourly.dropWhile { !it.isNight() }.takeWhile { it.isNight() }
    if (night.isEmpty()) return null
    return TonightForecast(
        lowC = night.minOf { it.tempC },
        windMs = night.mapNotNull { it.windMs }.maxOrNull(),
        rainFrom = night.firstOrNull { it.isWet() }?.time,
        rainMm = night.sumOf { it.precipitationMm ?: 0.0 },
    )
}

private fun HourlyForecast.isNight(): Boolean = time >= NightStart || time < NightEnd
