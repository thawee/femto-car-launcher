package io.github.seijikohara.femto.ui.camp.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.BatteryCharging
import com.composables.icons.lucide.BatteryMedium
import com.composables.icons.lucide.Bluetooth
import com.composables.icons.lucide.Droplets
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Refrigerator
import com.composables.icons.lucide.Thermometer
import com.composables.icons.lucide.TriangleAlert
import com.composables.icons.lucide.Waves
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampBroadcastView
import io.github.seijikohara.femto.data.devices.CampDeviceState
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.data.devices.CampFridge
import io.github.seijikohara.femto.data.devices.CampGreyTank
import io.github.seijikohara.femto.data.devices.CampSensor
import io.github.seijikohara.femto.data.devices.CampWater
import io.github.seijikohara.femto.data.devices.FridgeReading
import io.github.seijikohara.femto.data.devices.warningLabelOrNull
import io.github.seijikohara.femto.ui.camp.CampAction
import io.github.seijikohara.femto.ui.camp.CampDevicesUiState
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

/**
 * The camping devices, side by side, and the ways to add one or leave them to a phone app. A tap on a
 * device opens its details; on a battery Goodmiles still reads, it opens Goodmiles.
 */
@Composable
internal fun CampDevices(
    state: CampDevicesUiState,
    editing: Boolean,
    columns: Int,
    temperatureUnit: TemperatureUnit,
    onOpenGoodmiles: () -> Unit,
    onAction: (CampAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var opened by remember { mutableStateOf<String?>(null) }
    state.added.firstOrNull { it.address == opened }?.let { device ->
        CampDeviceDialog(
            device = device,
            view = state.views.firstOrNull { it.address == device.address },
            temperatureUnit = temperatureUnit,
            onSave = { onAction(CampAction.SaveDevice(it)) },
            onDelete = { onAction(CampAction.DeleteDevice(device.address)) },
            onDismiss = { opened = null },
        )
    }
    state.search?.let { AddDeviceDialog(search = it, temperatureUnit = temperatureUnit, onAction = onAction) }
    val perRow = columns.coerceAtMost(2)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
        CampSectionTitle(text = stringResource(R.string.camp_devices))
        state.views.chunked(perRow).forEach { row ->
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
            ) {
                row.forEach { view ->
                    DeviceCard(
                        view = view,
                        temperatureUnit = temperatureUnit,
                        onClick = { view.address?.let { opened = it } ?: onOpenGoodmiles() },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                if (row.size < perRow && state.views.size > perRow) Spacer(modifier = Modifier.weight(1f))
            }
        }
        val buttons =
            buildList<@Composable (Modifier) -> Unit> {
                if (editing || state.views.isEmpty()) {
                    add { cell ->
                        CampButton(
                            icon = Lucide.Plus,
                            label = stringResource(R.string.camp_device_add),
                            onClick = { onAction(CampAction.SearchDevices) },
                            modifier = cell,
                        )
                    }
                }
                if (state.added.isNotEmpty() && (editing || state.paused)) {
                    add { cell ->
                        CampButton(
                            icon = if (state.paused) Lucide.Bluetooth else Lucide.Pause,
                            label =
                                stringResource(
                                    if (state.paused) R.string.camp_device_resume else R.string.camp_device_pause,
                                ),
                            onClick = { onAction(CampAction.PauseDevices(!state.paused)) },
                            modifier = cell,
                        )
                    }
                }
            }
        if (buttons.isNotEmpty()) ButtonGrid(buttons, perRow)
    }
}

@Composable
private fun DeviceCard(
    view: CampDeviceView,
    temperatureUnit: TemperatureUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier =
        modifier
            .heightIn(min = FemtoDimens.MinTouchTarget)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = CARD_FILL_ALPHA))
            .expandOnClick(
                stringResource(if (view.address == null) R.string.camp_battery_open else R.string.camp_device_edit),
                onClick,
            ).padding(FemtoDimens.CardPadding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    val ink = if (view.hasWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    FemtoIcon(
        imageVector = if (view.hasWarning) Lucide.TriangleAlert else view.icon,
        contentDescription = null,
        tint = ink,
        modifier = Modifier.size(FemtoDimens.ControlIconSize),
    )
    Column(modifier = Modifier.weight(1f)) {
        Text(
            text = view.name,
            style = MaterialTheme.typography.titleMedium.contentDirection(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = view.summary(temperatureUnit),
            style = MaterialTheme.typography.bodyLarge,
            color = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        view.readings(temperatureUnit)?.let {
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
    view.headline(temperatureUnit)?.let {
        Text(text = it, style = MaterialTheme.typography.headlineMedium, color = ink, maxLines = 1)
    }
}

internal val CampDeviceView.icon: ImageVector
    get() =
        when (this) {
            is CampBattery -> if ((powerWatts ?: 0) > 0) Lucide.BatteryCharging else Lucide.BatteryMedium
            is CampFridge -> Lucide.Refrigerator
            is CampSensor -> Lucide.Thermometer
            is CampWater -> Lucide.Droplets
            is CampGreyTank -> Lucide.Waves
        }

internal fun CampDeviceView.headline(temperatureUnit: TemperatureUnit): String? =
    when (this) {
        // The voltage stands in for a charge that is not known yet.
        is CampBattery -> chargePercent?.let { "$it%" } ?: voltageMillivolts?.let { voltsText(it / 1000.0) }

        is CampFridge -> reading?.let { temperatureUnit.degreesLabel(it.currentC) }

        is CampSensor -> reading?.let { temperatureUnit.degreesLabel(it.temperatureC) }

        is CampWater -> percent?.let { "$it%" }

        is CampGreyTank -> null
    }

/** With `+` while charging and a minus sign while in use. */
internal fun CampBattery.powerTextOrNull(): String? =
    powerWatts?.let { if (it > 0) "+$it W" else "$it W".replace('-', '\u2212') }

/** Null while there are readings. A sensor or tank is only listened to, so it has no connection to speak of. */
@Composable
internal fun CampDeviceView.stateLabelOrNull(): String? {
    val listened = this is CampBroadcastView || (this is CampBattery && metered)
    return when (state) {
        CampDeviceState.CONNECTED -> {
            null
        }

        CampDeviceState.PAUSED -> {
            stringResource(R.string.camp_battery_paused)
        }

        CampDeviceState.CONNECTING -> {
            stringResource(
                if (listened) R.string.camp_sensor_waiting else R.string.camp_battery_connecting,
            )
        }

        CampDeviceState.LOST -> {
            stringResource(if (listened) R.string.camp_sensor_waiting else R.string.camp_battery_lost)
        }
    }
}

@Composable
internal fun CampSensor.humidityTextOrNull(): String? =
    reading?.humidityPercent?.let { stringResource(R.string.camp_sensor_humidity, "$it%") }

internal fun CampWater.litresTextOrNull(): String? = litres?.let { "${it.roundToInt()} L" }

/** Null when nothing is known or the warning already says it. */
@Composable
internal fun CampGreyTank.fillTextOrNull(): String? =
    full?.takeUnless { hasWarning }?.let {
        stringResource(if (it) R.string.camp_tank_full else R.string.camp_tank_not_full)
    }

/** The warning first, then the time left, the set temperature or the connection. */
@Composable
private fun CampDeviceView.summary(temperatureUnit: TemperatureUnit): String =
    listOfNotNull(
        warningLabelOrNull()?.let { stringResource(it) },
        stateLabelOrNull()
            ?: when (this) {
                is CampBattery -> timeText()
                is CampFridge -> reading?.targetText(temperatureUnit)
                is CampSensor -> humidityTextOrNull()
                is CampWater -> litresTextOrNull()
                is CampGreyTank -> fillTextOrNull()
            },
    ).joinToString(" · ")

@Composable
private fun FridgeReading.targetText(temperatureUnit: TemperatureUnit): String =
    if (on) {
        stringResource(R.string.camp_fridge_set, temperatureUnit.degreesLabel(targetC))
    } else {
        stringResource(R.string.camp_fridge_off)
    }

@Composable
private fun CampBattery.timeText(): String? =
    when {
        chargePercent == null && metered -> {
            stringResource(R.string.camp_battery_charge_first)
        }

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

@Composable
private fun CampDeviceView.readings(temperatureUnit: TemperatureUnit): String? =
    when (this) {
        is CampBattery -> {
            listOfNotNull(
                powerTextOrNull(),
                voltageMillivolts?.let { voltsText(it / 1000.0) },
                temperatureC?.let { temperatureUnit.degreesLabel(it) },
            )
        }

        is CampFridge -> {
            listOfNotNull(
                reading?.takeIf { it.on }?.let {
                    stringResource(if (it.eco) R.string.camp_fridge_eco else R.string.camp_fridge_max)
                },
                reading?.let { voltsText(it.volts) },
            )
        }

        is CampSensor -> {
            listOfNotNull(reading?.batteryPercent?.let { stringResource(R.string.camp_sensor_battery, "$it%") })
        }

        is CampWater, is CampGreyTank -> {
            emptyList()
        }
    }.joinToString(" · ").ifEmpty { null }

internal fun voltsText(
    volts: Double,
    decimals: Int = 1,
): String = String.format(Locale.ROOT, "%.${decimals}f V", volts)
