package io.github.seijikohara.femto.ui.camp.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.composables.icons.lucide.BatteryMedium
import com.composables.icons.lucide.Bluetooth
import com.composables.icons.lucide.Droplets
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Minus
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Thermometer
import com.composables.icons.lucide.Waves
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceKind
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.data.devices.CampFridge
import io.github.seijikohara.femto.data.devices.DeviceProblem
import io.github.seijikohara.femto.data.devices.DeviceSearchPermissions
import io.github.seijikohara.femto.ui.camp.CampAction
import io.github.seijikohara.femto.ui.camp.DeviceSearch
import io.github.seijikohara.femto.ui.common.DialogButton
import io.github.seijikohara.femto.ui.common.DialogFullscreenEffect
import io.github.seijikohara.femto.ui.common.PanelIconButton
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.bidiIsolated
import io.github.seijikohara.femto.ui.locale.degreesLabel
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import java.util.Locale

/** Find a device nearby and add it; the launcher finds out by itself what it is. */
@Composable
internal fun AddDeviceDialog(
    search: DeviceSearch,
    temperatureUnit: TemperatureUnit,
    onAction: (CampAction) -> Unit,
) {
    // Also when the panel closes under the dialog as the van drives off.
    val act by rememberUpdatedState(onAction)
    DisposableEffect(Unit) { onDispose { act(CampAction.CloseDeviceSearch) } }
    if (search.identified != null) {
        CampDeviceDialog(
            device = search.identified,
            view = null,
            temperatureUnit = temperatureUnit,
            onSave = { onAction(CampAction.SaveDevice(it)) },
            onDelete = null,
            onDismiss = { onAction(CampAction.CloseDeviceSearch) },
        )
        return
    }
    val ask =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            onAction(CampAction.SearchDevices)
        }
    AlertDialog(
        onDismissRequest = { onAction(CampAction.CloseDeviceSearch) },
        title = { Text(stringResource(R.string.camp_device_add)) },
        text = {
            DialogFullscreenEffect()
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
            ) {
                Text(text = stringResource(R.string.camp_device_hint), style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = stringResource(R.string.camp_device_hint_sensor),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = search.statusText(),
                    style = MaterialTheme.typography.titleMedium,
                    color =
                        if (search.problem == null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                )
                search.nearby.forEach { device ->
                    CampButton(
                        icon =
                            when {
                                device.kind == CampDeviceKind.WATER -> Lucide.Droplets
                                device.kind == CampDeviceKind.GREY_TANK -> Lucide.Waves
                                device.kind == CampDeviceKind.SENSOR -> Lucide.Thermometer
                                device.likely -> Lucide.BatteryMedium
                                else -> Lucide.Bluetooth
                            },
                        label = device.name,
                        onClick = { onAction(CampAction.PickDevice(device)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            when (search.problem) {
                null -> {}

                DeviceProblem.NO_ACCESS -> {
                    DialogButton(
                        label = stringResource(R.string.camp_device_allow),
                        onClick = { ask.launch((DeviceSearchPermissions + WarningPermission).toTypedArray()) },
                    )
                }

                else -> {
                    DialogButton(
                        label = stringResource(R.string.camp_device_search_again),
                        onClick = { onAction(CampAction.SearchDevices) },
                    )
                }
            }
        },
        dismissButton = {
            DialogButton(
                label = stringResource(R.string.settings_cancel),
                onClick = { onAction(CampAction.CloseDeviceSearch) },
            )
        },
    )
}

// Asked along with the search, since the warnings are what a device is added for; the search does not depend on it.
private val WarningPermission =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        emptyList()
    }

@Composable
private fun DeviceSearch.statusText(): String =
    when {
        problem != null -> stringResource(problem.label)
        checking != null -> stringResource(R.string.camp_device_checking, checking.name.bidiIsolated())
        else -> stringResource(R.string.camp_device_searching)
    }

private val DeviceProblem.label: Int
    @StringRes get() =
        when (this) {
            DeviceProblem.BLUETOOTH_OFF -> R.string.camp_device_bluetooth_off
            DeviceProblem.LOCATION_OFF -> R.string.camp_device_location_off
            DeviceProblem.NO_ACCESS -> R.string.camp_device_access
            DeviceProblem.UNREACHABLE -> R.string.camp_device_unreachable
            DeviceProblem.UNSUPPORTED -> R.string.camp_device_unsupported
            DeviceProblem.ENCRYPTED -> R.string.camp_device_encrypted
        }

/**
 * Name [device] and set its warnings. [view] adds what the card has no room for, and [onDelete] is null for a device
 * that is not added yet.
 */
@Composable
internal fun CampDeviceDialog(
    device: CampDevice,
    view: CampDeviceView?,
    temperatureUnit: TemperatureUnit,
    onSave: (CampDevice) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var edited by remember(device.address) { mutableStateOf(device) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (onDelete == null) R.string.camp_device_add else R.string.camp_device_edit))
        },
        text = {
            DialogFullscreenEffect()
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
            ) {
                view?.problem?.let {
                    Text(
                        text = stringResource(it.label),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                (view as? CampBattery)?.let { BatteryDetails(it) }
                OutlinedTextField(
                    value = edited.name,
                    onValueChange = { edited = edited.copy(name = it.take(CampDevice.NAME_LENGTH)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.camp_link_name)) },
                )
                when (device.kind) {
                    CampDeviceKind.BATTERY -> {
                        LowWarning(R.string.camp_device_warn_low, edited) { edited = it }
                    }

                    CampDeviceKind.FRIDGE -> {
                        FridgeWarnings(edited, volts = (view as? CampFridge)?.reading?.volts) { edited = it }
                    }

                    CampDeviceKind.SENSOR -> {
                        SensorStatusBar(edited) { edited = it }
                        SensorWarnings(edited, temperatureUnit) { edited = it }
                    }

                    CampDeviceKind.WATER -> {
                        TankSize(edited) { edited = it }
                        LowWarning(R.string.camp_device_warn_water, edited) { edited = it }
                    }

                    CampDeviceKind.METERED_BATTERY -> {
                        BatterySize(edited) { edited = it }
                        LowWarning(R.string.camp_device_warn_low, edited) { edited = it }
                    }

                    CampDeviceKind.GREY_TANK -> {
                        SwitchRow(R.string.camp_device_warn_full, edited.warn) { edited = edited.copy(warn = it) }
                    }
                }
                Text(
                    text = stringResource(R.string.camp_device_warn_note),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            DialogButton(
                label = stringResource(R.string.camp_save),
                enabled = edited.name.isNotBlank(),
                onClick = {
                    onSave(edited.copy(name = edited.name.trim()))
                    onDismiss()
                },
            )
        },
        dismissButton = {
            onDelete?.let { delete ->
                DialogButton(
                    label = stringResource(R.string.camp_delete),
                    onClick = {
                        delete()
                        onDismiss()
                    },
                )
            }
            DialogButton(label = stringResource(R.string.settings_cancel), onClick = onDismiss)
        },
    )
}

@Composable
private fun BatteryDetails(battery: CampBattery) {
    if (battery.remainingMah != null && battery.fullMah != null) {
        DetailRow(
            R.string.camp_battery_held,
            String.format(Locale.ROOT, "%.1f / %.1f Ah", battery.remainingMah / 1000.0, battery.fullMah / 1000.0),
        )
    }
    battery.cellGapMillivolts?.let { DetailRow(R.string.camp_battery_cells, voltsText(it / 1000.0, decimals = 3)) }
    battery.cycles?.let { DetailRow(R.string.camp_battery_cycles, "$it") }
}

@Composable
private fun DetailRow(
    @StringRes label: Int,
    value: String,
) = Row(horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
    Text(
        text = stringResource(label),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.weight(1f),
    )
    Text(text = value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun TankSize(
    device: CampDevice,
    onChange: (CampDevice) -> Unit,
) {
    StepperTitle(R.string.camp_tank_size)
    LimitStepper(
        value = "${device.litres} L",
        lower = R.string.camp_tank_smaller,
        raise = R.string.camp_tank_larger,
    ) { up ->
        val litres = device.litres + if (up) LITRES_STEP else -LITRES_STEP
        onChange(device.copy(litres = litres.coerceIn(CampDevice.LitresRange)))
    }
}

@Composable
private fun BatterySize(
    device: CampDevice,
    onChange: (CampDevice) -> Unit,
) {
    StepperTitle(R.string.camp_battery_size)
    LimitStepper(
        value = "${device.ampHours} Ah",
        lower = R.string.camp_battery_smaller,
        raise = R.string.camp_battery_larger,
    ) { up ->
        val ampHours = device.ampHours + if (up) AMP_HOURS_STEP else -AMP_HOURS_STEP
        onChange(device.copy(ampHours = ampHours.coerceIn(CampDevice.AmpHoursRange)))
    }
}

@Composable
private fun StepperTitle(
    @StringRes title: Int,
) = Text(
    text = stringResource(title),
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.onSurface,
)

/** For the charge of a battery and the water in a tank. */
@Composable
private fun LowWarning(
    @StringRes label: Int,
    device: CampDevice,
    onChange: (CampDevice) -> Unit,
) {
    SwitchRow(label, device.warn) { onChange(device.copy(warn = it)) }
    if (device.warn) {
        LimitStepper("${device.lowPercent}%") { up ->
            val percent = device.lowPercent + if (up) PERCENT_STEP else -PERCENT_STEP
            onChange(device.copy(lowPercent = percent.coerceIn(CampDevice.LowPercentRange)))
        }
    }
}

@Composable
private fun FridgeWarnings(
    device: CampDevice,
    volts: Double?,
    onChange: (CampDevice) -> Unit,
) {
    SwitchRow(R.string.camp_device_warn_warm, device.warn, stringResource(R.string.camp_device_warn_warm_detail)) {
        onChange(device.copy(warn = it))
    }
    SwitchRow(R.string.camp_device_warn_supply, device.warnSupply) { onChange(device.copy(warnSupply = it)) }
    if (device.warnSupply) {
        LimitStepper(voltsText(device.supplyLimit(volts))) { up ->
            val tenths = device.supplyTenths + if (up) 1 else -1
            onChange(device.copy(supplyTenths = tenths.coerceIn(CampDevice.SupplyRange)))
        }
    }
}

@Composable
private fun SensorStatusBar(
    device: CampDevice,
    onChange: (CampDevice) -> Unit,
) {
    SwitchRow(
        label = R.string.camp_sensor_status_bar,
        checked = device.statusBar,
        detail =
            stringResource(
                R.string.camp_sensor_status_bar_detail,
                stringResource(R.string.settings_group_background_ranging),
            ),
    ) { onChange(device.copy(statusBar = it)) }
    if (device.statusBar) {
        SwitchRow(R.string.camp_sensor_inside, device.inside, stringResource(R.string.camp_sensor_inside_detail)) {
            onChange(device.copy(inside = it))
        }
    }
}

@Composable
private fun SensorWarnings(
    device: CampDevice,
    temperatureUnit: TemperatureUnit,
    onChange: (CampDevice) -> Unit,
) {
    SwitchRow(R.string.camp_device_warn_hot, device.warnHot) { onChange(device.copy(warnHot = it)) }
    if (device.warnHot) {
        LimitStepper(temperatureUnit.degreesLabel(device.hotC.toDouble())) { up ->
            val celsius = device.hotC + if (up) 1 else -1
            onChange(device.copy(hotC = celsius.coerceIn(CampDevice.HotRange)))
        }
    }
    SwitchRow(R.string.camp_device_warn_cold, device.warnCold) { onChange(device.copy(warnCold = it)) }
    if (device.warnCold) {
        LimitStepper(temperatureUnit.degreesLabel(device.coldC.toDouble())) { up ->
            val celsius = device.coldC + if (up) 1 else -1
            onChange(device.copy(coldC = celsius.coerceIn(CampDevice.ColdRange)))
        }
    }
}

@Composable
private fun SwitchRow(
    @StringRes label: Int,
    checked: Boolean,
    detail: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) = Row(
    modifier =
        Modifier
            .fillMaxWidth()
            .heightIn(min = FemtoDimens.MinTouchTarget)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    Column(modifier = Modifier.weight(1f)) {
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        detail?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
    }
    Switch(checked = checked, onCheckedChange = null)
}

@Composable
private fun LimitStepper(
    value: String,
    @StringRes lower: Int = R.string.camp_device_lower,
    @StringRes raise: Int = R.string.camp_device_raise,
    onStep: (up: Boolean) -> Unit,
) = Row(verticalAlignment = Alignment.CenterVertically) {
    PanelIconButton(
        icon = Lucide.Minus,
        description = stringResource(lower),
        onClick = { onStep(false) },
    )
    Text(text = value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
    PanelIconButton(
        icon = Lucide.Plus,
        description = stringResource(raise),
        onClick = { onStep(true) },
    )
}

private const val PERCENT_STEP = 5
private const val LITRES_STEP = 5
private const val AMP_HOURS_STEP = 10
