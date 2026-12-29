package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.data.weather.airQualityBand
import io.github.seijikohara.femto.ui.camp.CampFormats
import io.github.seijikohara.femto.ui.camp.tonightOrNull
import io.github.seijikohara.femto.ui.common.DialogButton
import io.github.seijikohara.femto.ui.common.DialogFullscreenEffect
import io.github.seijikohara.femto.ui.common.expandOnClick
import io.github.seijikohara.femto.ui.common.imageVector
import io.github.seijikohara.femto.ui.home.components.asOfCaption
import io.github.seijikohara.femto.ui.home.components.clockTimeFormatter
import io.github.seijikohara.femto.ui.home.components.rememberWeatherFresh
import io.github.seijikohara.femto.ui.locale.degreesLabel
import io.github.seijikohara.femto.ui.locale.precipitationUnitLabel
import io.github.seijikohara.femto.ui.locale.precipitationValueLabel
import io.github.seijikohara.femto.ui.locale.windLabel
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import java.time.LocalTime
import kotlin.math.roundToInt

private const val CARD_FILL_ALPHA = 0.06f

/** The coming night: lowest temperature, rain, strongest wind, sunset and sunrise. A tap opens the weather panel. */
@Composable
internal fun TonightCard(
    weather: WeatherSnapshot?,
    formats: CampFormats,
    onOpenWeather: () -> Unit,
    modifier: Modifier = Modifier,
    spots: List<SavedPlace> = emptyList(),
    selectedSpotId: Long? = null,
    loading: Boolean = false,
    onSelectSpot: (Long?) -> Unit = {},
) {
    val pointSpots = spots.filter { it.target is PlaceTarget.Point }
    val selectedSpot = pointSpots.firstOrNull { it.id == selectedSpotId }
    var pickingSpot by remember { mutableStateOf(false) }
    if (pickingSpot) {
        SpotWeatherDialog(
            spots = pointSpots,
            onPick = { id ->
                pickingSpot = false
                onSelectSpot(id)
            },
            onDismiss = { pickingSpot = false },
        )
    }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = FemtoDimens.MinTouchTarget)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = CARD_FILL_ALPHA))
                .then(
                    if (weather == null || selectedSpot != null) {
                        Modifier
                    } else {
                        Modifier.expandOnClick(stringResource(R.string.weather_expand), onOpenWeather)
                    },
                ).padding(FemtoDimens.CardPadding),
        verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    ) {
        CampSectionTitle(text = stringResource(R.string.camp_tonight)) {
            if (pointSpots.isNotEmpty()) {
                CampTextButton(
                    label = selectedSpot?.title ?: stringResource(R.string.camp_weather_here),
                    onClick = { pickingSpot = true },
                )
            } else if (weather != null && !rememberWeatherFresh(weather)) {
                Text(
                    text = asOfCaption(weather.fetchedAt, formats.is24Hour),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val tonight = weather?.let { tonightOrNull(it.hourly) }
        if (loading) {
            Text(text = stringResource(R.string.camp_weather_loading), style = MaterialTheme.typography.bodyLarge)
            return@Column
        }
        if (weather == null || tonight == null) {
            Text(text = stringResource(R.string.weather_unavailable), style = MaterialTheme.typography.bodyLarge)
            return@Column
        }
        val clock = clockTimeFormatter(formats.is24Hour, LocalLocale.current.platformLocale)
        val time = { at: LocalTime -> at.format(clock) }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
        ) {
            Reading(stringResource(R.string.camp_low), formats.temperatureUnit.degreesLabel(tonight.lowC))
            Reading(
                label =
                    tonight.rainFrom
                        ?.let { stringResource(R.string.camp_rain_from, time(it)) }
                        ?: stringResource(R.string.camp_rain),
                value =
                    if (tonight.rainFrom == null) {
                        stringResource(R.string.weather_precip_none)
                    } else {
                        "${precipitationValueLabel(tonight.rainMm, formats.speedUnit)} " +
                            precipitationUnitLabel(formats.speedUnit)
                    },
            )
            tonight.windMs?.let { Reading(stringResource(R.string.camp_wind), windLabel(it, formats.speedUnit)) }
            weather.sunset?.let { Reading(stringResource(R.string.camp_sunset), time(it)) }
            weather.sunrise?.let { Reading(stringResource(R.string.camp_sunrise), time(it)) }
            weather.pm25UgM3?.let { pm25 ->
                val band = airQualityBand(pm25)
                Reading(
                    label = stringResource(R.string.weather_pm25),
                    value = stringResource(R.string.weather_pm25_value, pm25.roundToInt()),
                    warning = band.isWarning,
                )
            }
        }
    }
}

@Composable
private fun SpotWeatherDialog(
    spots: List<SavedPlace>,
    onPick: (Long?) -> Unit,
    onDismiss: () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.camp_weather_pick_spot)) },
    text = {
        DialogFullscreenEffect()
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
        ) {
            CampButton(
                icon = Lucide.MapPin,
                label = stringResource(R.string.camp_weather_here),
                onClick = { onPick(null) },
                modifier = Modifier.fillMaxWidth(),
            )
            spots.forEach { spot ->
                CampButton(
                    icon = spot.displayIcon.imageVector,
                    label = spot.title,
                    onClick = { onPick(spot.id) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    },
    confirmButton = {
        DialogButton(label = stringResource(R.string.settings_cancel), onClick = onDismiss)
    },
)

@Composable
private fun Reading(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    warning: Boolean = false,
) = Column(modifier = modifier.semantics(mergeDescendants = true) {}) {
    Text(
        text = value,
        style = MaterialTheme.typography.headlineSmall,
        color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
    )
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}
