package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Moon
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.data.weather.airQualityBand
import io.github.seijikohara.femto.ui.camp.tonightOrNull
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.GlassSurface
import io.github.seijikohara.femto.ui.common.expandOnClick
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.degreesLabel
import io.github.seijikohara.femto.ui.locale.precipitationUnitLabel
import io.github.seijikohara.femto.ui.locale.precipitationValueLabel
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import kotlin.math.roundToInt

/**
 * Compact 2-line dashboard Tonight card: shows tonight's overnight low, rain risk,
 * sunset/sunrise time, and PM2.5 air quality at a glance even while driving toward camp.
 * A tap opens the full Weather panel.
 */
@Composable
internal fun DashboardTonightCard(
    weather: WeatherSnapshot,
    temperatureUnit: TemperatureUnit,
    speedUnit: SpeedUnit,
    is24Hour: Boolean,
    onExpand: () -> Unit,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    modifier: Modifier = Modifier,
) {
    val tonight = tonightOrNull(weather.hourly) ?: return
    val clock = clockTimeFormatter(is24Hour, LocalLocale.current.platformLocale)
    val sunSummary =
        listOfNotNull(
            weather.sunset?.let { "${stringResource(R.string.camp_sunset)} ${it.format(clock)}" },
            weather.sunrise?.let { "${stringResource(R.string.camp_sunrise)} ${it.format(clock)}" },
        ).firstOrNull()
    val rainText =
        if (tonight.rainFrom == null) {
            stringResource(R.string.weather_precip_none)
        } else {
            val amount = "${precipitationValueLabel(tonight.rainMm, speedUnit)} ${precipitationUnitLabel(speedUnit)}"
            "${stringResource(R.string.camp_rain_from, tonight.rainFrom.format(clock))} · $amount"
        }
    val lowText = "${stringResource(R.string.camp_low)} ${temperatureUnit.degreesLabel(tonight.lowC)}"
    val pm25 = weather.pm25UgM3
    val smoky = pm25 != null && airQualityBand(pm25).isWarning

    GlassSurface(hazeState = hazeState, glassConfig = glassConfig, modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .expandOnClick(stringResource(R.string.weather_expand), onExpand)
                    .heightIn(min = FemtoDimens.MinTouchTarget)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp, alignment = Alignment.CenterVertically),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FemtoIcon(
                        imageVector = Lucide.Moon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(FemtoDimens.InlineIconSize),
                    )
                    Text(
                        text = stringResource(R.string.camp_tonight),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                if (sunSummary != null) {
                    Text(
                        text = sunSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = lowText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = rainText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (pm25 != null) {
                    val pmLabel = stringResource(R.string.weather_pm25)
                    val pmValue = stringResource(R.string.weather_pm25_value, pm25.roundToInt())
                    Text(
                        text = "$pmLabel $pmValue",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (smoky) FontWeight.SemiBold else FontWeight.Normal,
                        color =
                            if (smoky) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            }
        }
    }
}
