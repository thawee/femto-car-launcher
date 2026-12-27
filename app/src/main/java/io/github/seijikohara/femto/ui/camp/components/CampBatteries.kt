package io.github.seijikohara.femto.ui.camp.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.BatteryCharging
import com.composables.icons.lucide.BatteryMedium
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.TriangleAlert
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.goodmiles.CampBattery
import io.github.seijikohara.femto.data.goodmiles.CampBatteryState
import io.github.seijikohara.femto.data.goodmiles.CampBatteryWarning
import io.github.seijikohara.femto.ui.common.expandOnClick
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.locale.degreesLabel
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import java.util.Locale
import kotlin.math.roundToInt

private const val CARD_FILL_ALPHA = 0.06f
private const val MINUTES_PER_HOUR = 60
private const val MINUTE_STEP = 5

// Beyond four days the number says nothing more, and a nearly idle battery would show hundreds of hours.
private const val MOST_HOURS = 96

/** The camping batteries Goodmiles reads, side by side; nothing without any. A tap opens Goodmiles. */
@Composable
internal fun CampBatteries(
    batteries: List<CampBattery>,
    columns: Int,
    temperatureUnit: TemperatureUnit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (batteries.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
        CampSectionTitle(text = stringResource(R.string.camp_batteries))
        batteries.chunked(columns.coerceAtMost(2)).forEach { row ->
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
            ) {
                row.forEach { battery ->
                    BatteryCard(battery, temperatureUnit, onOpen, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun BatteryCard(
    battery: CampBattery,
    temperatureUnit: TemperatureUnit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier =
        modifier
            .heightIn(min = FemtoDimens.MinTouchTarget)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = CARD_FILL_ALPHA))
            .expandOnClick(stringResource(R.string.camp_battery_open), onOpen)
            .padding(FemtoDimens.CardPadding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    val ink = if (battery.warning == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
    FemtoIcon(
        imageVector =
            when {
                battery.warning != null -> Lucide.TriangleAlert
                (battery.powerWatts ?: 0) > 0 -> Lucide.BatteryCharging
                else -> Lucide.BatteryMedium
            },
        contentDescription = null,
        tint = ink,
        modifier = Modifier.size(FemtoDimens.ControlIconSize),
    )
    Column(modifier = Modifier.weight(1f)) {
        Text(
            text = battery.name,
            style = MaterialTheme.typography.titleMedium.contentDirection(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = battery.summary(),
            style = MaterialTheme.typography.bodyLarge,
            color = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        battery.readings(temperatureUnit)?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    battery.chargePercent?.let {
        Text(text = "$it%", style = MaterialTheme.typography.headlineMedium, color = ink, maxLines = 1)
    }
}

/** The warning first, then the time left or the connection. */
@Composable
private fun CampBattery.summary(): String =
    listOfNotNull(
        warning?.let { stringResource(it.label) },
        when (state) {
            CampBatteryState.CONNECTING -> stringResource(R.string.camp_battery_connecting)
            CampBatteryState.LOST -> stringResource(R.string.camp_battery_lost)
            CampBatteryState.PAUSED -> stringResource(R.string.camp_battery_paused)
            CampBatteryState.CONNECTED -> timeText()
        },
    ).joinToString(" · ")

@Composable
private fun CampBattery.timeText(): String? =
    when {
        minutesLeft != null && minutesLeft > MOST_HOURS * MINUTES_PER_HOUR -> {
            stringResource(R.string.camp_battery_days)
        }

        minutesLeft != null -> {
            roundedTime(minutesLeft, R.string.camp_battery_minutes_left, R.string.camp_battery_hours_left)
        }

        minutesToFull != null -> {
            roundedTime(
                minutesToFull.coerceAtMost(MOST_HOURS * MINUTES_PER_HOUR),
                R.string.camp_battery_minutes_to_full,
                R.string.camp_battery_hours_to_full,
            )
        }

        else -> {
            null
        }
    }

/** Rounded as Goodmiles rounds it: the estimate is no better than that. */
@Composable
private fun roundedTime(
    minutes: Int,
    @StringRes inMinutes: Int,
    @StringRes inHours: Int,
): String =
    if (minutes < MINUTES_PER_HOUR) {
        stringResource(inMinutes, "${(minutes / MINUTE_STEP * MINUTE_STEP).coerceAtLeast(MINUTE_STEP)}")
    } else {
        stringResource(inHours, "${(minutes / MINUTES_PER_HOUR.toDouble()).roundToInt()}")
    }

private fun CampBattery.readings(temperatureUnit: TemperatureUnit): String? =
    listOfNotNull(
        powerWatts?.let { if (it > 0) "+$it W" else "$it W".replace('-', '\u2212') },
        voltageMillivolts?.let { String.format(Locale.ROOT, "%.1f V", it / 1000.0) },
        temperatureC?.let { temperatureUnit.degreesLabel(it) },
    ).joinToString(" · ").ifEmpty { null }

private val CampBatteryWarning.label: Int
    @StringRes get() =
        when (this) {
            CampBatteryWarning.LOW -> R.string.camp_battery_low
            CampBatteryWarning.HOT -> R.string.camp_battery_hot
            CampBatteryWarning.FAULT -> R.string.camp_battery_fault
        }
