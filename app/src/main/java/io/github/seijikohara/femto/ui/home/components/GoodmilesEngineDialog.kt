package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Gauge
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.TriangleAlert
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.goodmiles.DtcCatalog
import io.github.seijikohara.femto.data.goodmiles.GoodmilesConnection
import io.github.seijikohara.femto.data.goodmiles.GoodmilesScreen
import io.github.seijikohara.femto.data.goodmiles.GoodmilesSnapshot
import io.github.seijikohara.femto.data.goodmiles.formatContinuousDrive
import io.github.seijikohara.femto.ui.common.DialogButton
import io.github.seijikohara.femto.ui.common.DialogFullscreenEffect
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.displayDegrees
import io.github.seijikohara.femto.ui.locale.label
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import java.util.Locale

/**
 * Unified in-launcher Live Engine & Van Panel powered by Goodmiles OBD2 telemetry.
 * Shows live engine gauges, fuel tank range, next service due, expiring vehicle papers,
 * and plain-English offline fault-code help without leaving Goodmiles Cabin.
 */
@Composable
internal fun GoodmilesEngineDialog(
    snapshot: GoodmilesSnapshot,
    temperatureUnit: TemperatureUnit,
    onOpenGoodmiles: () -> Unit,
    moving: Boolean,
    onScreen: (GoodmilesScreen) -> Unit,
    onDismiss: () -> Unit,
) {
    val statusLabel =
        when (snapshot.connection) {
            GoodmilesConnection.INACTIVE -> stringResource(R.string.goodmiles_inactive)
            GoodmilesConnection.CONNECTING -> stringResource(R.string.goodmiles_connecting)
            GoodmilesConnection.CONNECTED -> stringResource(R.string.goodmiles_connected)
            GoodmilesConnection.LOST -> stringResource(R.string.goodmiles_lost)
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FemtoIcon(
                    imageVector = Lucide.Gauge,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Column {
                    Text(
                        text = snapshot.carName ?: stringResource(R.string.goodmiles_name),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            if (snapshot.connection == GoodmilesConnection.LOST || snapshot.milOn) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            }
        },
        text = {
            DialogFullscreenEffect()
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (snapshot.milOn || snapshot.dtcCodes.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.goodmiles_check_engine),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                VehicleActions(moving = moving) {
                    onDismiss()
                    onScreen(it)
                }
                val metrics =
                    buildList {
                        snapshot.rpm?.let { add("RPM" to String.format(Locale.US, "%,d", it)) }
                        snapshot.coolantC?.let {
                            add(
                                "Coolant" to
                                    "${temperatureUnit.displayDegrees(it.toDouble())}${temperatureUnit.label()}",
                            )
                        }
                        snapshot.atfC?.let {
                            add("ATF" to "${temperatureUnit.displayDegrees(it.toDouble())}${temperatureUnit.label()}")
                        }
                        snapshot.batteryV?.let { add("Battery" to String.format(Locale.US, "%.1f V", it)) }
                        snapshot.boostKpa?.let { add("Boost" to "$it kPa") }
                        snapshot.loadPct?.let { add("Load" to "$it%") }
                        snapshot.intakeC?.let {
                            add(
                                "Intake" to
                                    "${temperatureUnit.displayDegrees(it.toDouble())}${temperatureUnit.label()}",
                            )
                        }
                        snapshot.fuelRailMpa?.let { add("Fuel rail" to String.format(Locale.US, "%.0f MPa", it)) }
                        snapshot.odometerKm?.let { add("Odometer" to String.format(Locale.US, "%,d km", it)) }
                        snapshot.rangeKm?.let { add("Est. range" to String.format(Locale.US, "~%,d km", it)) }
                        snapshot.continuousDriveMin?.takeIf { it > 0 }?.let {
                            add("Since rest" to formatContinuousDrive(it))
                        }
                    }
                if (metrics.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        metrics.forEach { (k, v) ->
                            EngineMetricTile(label = k, value = v)
                        }
                    }
                }

                if (snapshot.breakDue) {
                    val mins = (snapshot.continuousDriveMin ?: 120).coerceAtLeast(1)
                    EngineStatusBanner(
                        title = "Coffee break",
                        detail = "${formatContinuousDrive(mins)} continuous driving — time for a rest stop",
                        warn = true,
                    )
                }

                snapshot.nextService?.let { service ->
                    EngineStatusBanner(
                        title = "Next service",
                        detail = service,
                        warn = snapshot.nextServiceOverdue,
                    )
                }

                snapshot.expiringPaper?.let { paper ->
                    EngineStatusBanner(
                        title = "Vehicle paper",
                        detail = paper,
                        warn = true,
                    )
                }

                if (snapshot.dtcCodes.isNotEmpty()) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FemtoIcon(
                                imageVector = Lucide.TriangleAlert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(FemtoDimens.InlineIconSize),
                            )
                            Text(
                                text = "Active fault codes (${snapshot.dtcCodes.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        snapshot.dtcCodes.forEach { rawCode ->
                            val dtc = DtcCatalog.describe(rawCode)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${dtc.code} · ${dtc.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Text(
                                    text = dtc.advice,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            DialogButton(
                label = stringResource(R.string.goodmiles_speed_dial),
                onClick = {
                    onDismiss()
                    onOpenGoodmiles()
                },
            )
        },
        dismissButton = {
            DialogButton(
                label = stringResource(R.string.settings_dialog_close),
                onClick = onDismiss,
            )
        },
    )
}

@Composable
private fun VehicleActions(
    moving: Boolean,
    onScreen: (GoodmilesScreen) -> Unit,
) {
    val actions = buildList {
        add(GoodmilesScreen.ENGINE to R.string.goodmiles_engine)
        if (!moving) {
            add(GoodmilesScreen.FUEL to R.string.goodmiles_fuel)
            add(GoodmilesScreen.MAINTENANCE to R.string.goodmiles_maintenance)
            add(GoodmilesScreen.CONNECTION to R.string.goodmiles_connection)
        }
    }
    actions.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { (screen, label) ->
                FilledTonalButton(
                    onClick = { onScreen(screen) },
                    modifier = Modifier.weight(1f).heightIn(min = FemtoDimens.MinTouchTarget),
                ) {
                    Text(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun EngineMetricTile(
    label: String,
    value: String,
) = Column(
    modifier =
        Modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun EngineStatusBanner(
    title: String,
    detail: String,
    warn: Boolean,
) = Column(
    modifier =
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(
                if (warn) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ).padding(horizontal = 12.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color =
            if (warn) {
                MaterialTheme.colorScheme.onTertiaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
    )
    Text(
        text = detail,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color =
            if (warn) {
                MaterialTheme.colorScheme.onTertiaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
    )
}
