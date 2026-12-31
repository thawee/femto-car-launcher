package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampDeviceState
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.data.devices.CampFridge
import io.github.seijikohara.femto.data.devices.UseWatch
import io.github.seijikohara.femto.data.devices.warningLabelOrNull
import io.github.seijikohara.femto.data.goodmiles.GoodmilesRepository
import io.github.seijikohara.femto.ui.camp.CampFormats
import io.github.seijikohara.femto.ui.common.ImmersiveSheetEffect
import io.github.seijikohara.femto.ui.home.components.clockTimeFormatter
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import java.time.Clock
import java.time.LocalTime
import java.util.Locale

@Composable
internal fun CampEnergyDialog(
    devices: List<CampDeviceView>,
    sunrise: LocalTime?,
    formats: CampFormats,
    onClose: () -> Unit,
) = Dialog(
    onDismissRequest = onClose,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) {
    ImmersiveSheetEffect(fullscreen = true)
    val clock = remember { Clock.systemDefaultZone() }
    val resolver = LocalContext.current.contentResolver
    val snapshots = remember(resolver) { GoodmilesRepository(resolver, isInstalled = { false }).snapshots }
    val vehicle by snapshots.collectAsStateWithLifecycle(initialValue = null)
    CampEnergyDashboard(devices, sunrise, currentCampTime(clock), formats, onClose, vehicleVolts = vehicle?.batteryV)
}

@Composable
internal fun CampEnergyDashboard(
    devices: List<CampDeviceView>,
    sunrise: LocalTime?,
    now: LocalTime,
    formats: CampFormats,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    vehicleVolts: Double? = null,
) {
    val batteries = devices.filterIsInstance<CampBattery>()
    // Preserve unclassified devices by name until the first reading identifies the voltage.
    val cards = listOf(24, 12).flatMap { volts ->
        batteries.filter { it.nominalVolts == volts }.ifEmpty { listOf(null) }.map { volts to it }
    } + batteries.filter { it.nominalVolts !in listOf(12, 24) }.map { null to it }
    Surface(modifier.fillMaxSize()) {
        Column(Modifier.padding(FemtoDimens.ScreenPadding)) {
            CampSectionTitle(text = stringResource(R.string.status_battery)) {
                CampTextButton(stringResource(R.string.edit_done), onClose)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val columns = if (maxWidth >= 600.dp) 2 else 1
                val gaps = Arrangement.spacedBy(FemtoDimens.SheetGap)
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = gaps) {
                    vehicleVolts?.takeIf { it.isFinite() && it > 0 }?.let {
                        Text("OBD · " + voltsText(it), style = MaterialTheme.typography.titleMedium)
                    }
                    cards.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = gaps) {
                            row.forEach { (volts, battery) ->
                                BatteryCard(volts, battery, sunrise, now, formats.is24Hour, Modifier.weight(1f))
                            }
                        }
                    }
                    devices.filterIsInstance<CampFridge>().forEach { fridge ->
                        Text(
                            listOfNotNull(
                                fridge.name,
                                fridge.headline(formats.temperatureUnit),
                                fridge.summary(formats.temperatureUnit),
                            ).filter {
                                it.isNotBlank()
                            }.joinToString(" · "),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryReadings(
    battery: CampBattery,
    sunrise: LocalTime?,
    now: LocalTime,
    is24Hour: Boolean,
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    battery.stateLabelOrNull()?.let {
        Text(it)
        return@Column
    }
    battery.chargePercent?.let { percent ->
        Text("$percent%", style = MaterialTheme.typography.displayMedium)
        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
    }
    val readings = listOfNotNull(
        battery.voltageMillivolts?.let { voltsText(it / 1000.0, 2) },
        battery.currentMa?.let { String.format(Locale.ROOT, "%+.1f A", it / 1000.0) },
        battery.powerTextOrNull(),
    )
    if (readings.isNotEmpty()) Text(readings.joinToString(" · "), style = MaterialTheme.typography.titleMedium)
    val projected = sunriseChargeOrNull(battery, sunrise, now)
    battery.timeText()?.let {
        val label = if ((battery.minutesLeft ?: 0) > 0) stringResource(R.string.camp_energy_reserve) + " · " else ""
        Text(label + it, style = MaterialTheme.typography.titleMedium)
    }
    if (sunrise != null && projected != null) {
        val clock = clockTimeFormatter(is24Hour, LocalLocale.current.platformLocale)
        Text(
            stringResource(R.string.camp_energy_sunrise, sunrise.format(clock)) + " · $projected%",
            style = MaterialTheme.typography.titleLarge,
        )
    }
    val warning = battery.warningLabelOrNull()
    val status = warning ?: battery.energyStatus(projected) ?: return@Column
    val alert =
        warning != null || status == R.string.camp_energy_reserve_now || status == R.string.camp_energy_low ||
            status == R.string.camp_energy_conserve
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (alert) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            stringResource(status),
            Modifier.fillMaxWidth().padding(12.dp),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

internal fun CampBattery.energyStatus(projected: Int?): Int? =
    when {
        state != CampDeviceState.CONNECTED -> null
        (powerWatts ?: 0) > 0 -> R.string.camp_energy_charging
        minutesLeft == 0 || (chargePercent ?: 100) <= UseWatch.RESERVE_PERCENT -> R.string.camp_energy_reserve_now
        projected != null && projected <= UseWatch.RESERVE_PERCENT -> R.string.camp_energy_low
        projected != null && projected <= UseWatch.RESERVE_PERCENT + 10 -> R.string.camp_energy_conserve
        projected != null -> R.string.camp_energy_comfort
        minutesLeft != null || chargePercent == null -> null
        powerWatts == 0 -> R.string.camp_energy_idle
        else -> R.string.camp_energy_estimating
    }

@Composable
private fun BatteryCard(
    volts: Int?,
    battery: CampBattery?,
    sunrise: LocalTime?,
    now: LocalTime,
    is24Hour: Boolean,
    modifier: Modifier = Modifier,
) {
    val title = when (volts) {
        24 -> stringResource(R.string.camp_energy_ac)
        12 -> stringResource(R.string.camp_energy_house)
        else -> battery?.name.orEmpty()
    }
    Surface(
        modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (battery == null) {
                Text(stringResource(R.string.camp_energy_unmonitored))
            } else {
                if (title != battery.name) Text(battery.name)
                BatteryReadings(battery, sunrise, now, is24Hour)
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun EnergyPreview() {
    FemtoTheme {
        CampEnergyDashboard(
            devices = listOf(
                CampBattery(
                    "JK",
                    CampDeviceState.CONNECTED,
                    chargePercent = 92,
                    powerWatts = -590,
                    voltageMillivolts = 26200,
                    minutesLeft = 599,
                    remainingMah = 287040,
                    fullMah = 312000,
                    currentMa = -22500,
                    nominalVolts = 24,
                ),
            ),
            sunrise = LocalTime.of(6, 15),
            now = LocalTime.of(22, 30),
            formats = CampFormats(true, SpeedUnit.KILOMETERS_PER_HOUR, TemperatureUnit.CELSIUS),
            onClose = {},
        )
    }
}
